package com.tarnvik.publicbackend.commuter.port.outgoing.rest.icloud;

import com.tarnvik.publicbackend.commuter.model.commute.OfficeCalendarEvent;
import com.tarnvik.publicbackend.commuter.service.util.OfficeCalendarUtil;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientResponseException;

import java.net.URI;
import java.net.http.HttpClient;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.List;
import java.util.Optional;

/**
 * The calendar that marks the office days, read from the public link iCloud gives a shared calendar.
 * <p>
 * <b>The link must never be logged.</b> Whoever has it can read the calendar, and the log is copied elsewhere. Spring
 * and the JDK put the address in their exception messages, so neither messages nor stack traces are logged here.
 */
@Slf4j
@Component
public class OfficeCalendarProvider {
  /** What iCloud's links start with. It is meant to open a calendar app, and is ordinary https underneath. */
  private static final String WEBCAL = "webcal://";

  private static final int MAX_ATTEMPTS = 2;

  /** For connecting and for the answer, each. */
  private static final Duration TIMEOUT = Duration.ofSeconds(10);
  private static final Duration RETRY_DELAY = Duration.ofSeconds(5);

  private final String link;
  private final Duration retryDelay;
  private final RestClient restClient;

  @Autowired
  public OfficeCalendarProvider(@Value("${app.commute.calendar-url}") String link) {
    this(link, TIMEOUT, RETRY_DELAY);
  }

  OfficeCalendarProvider(String link, Duration timeout, Duration retryDelay) {
    this.link = link.strip();
    this.retryDelay = retryDelay;
    HttpClient httpClient = HttpClient.newBuilder()
      .connectTimeout(timeout).followRedirects(HttpClient.Redirect.NORMAL).build();
    JdkClientHttpRequestFactory requestFactory = new JdkClientHttpRequestFactory(httpClient);
    requestFactory.setReadTimeout(timeout);
    this.restClient = RestClient.builder().requestFactory(requestFactory).build();
  }

  /** Whether there is a calendar to read at all. */
  public boolean isConfigured() {
    return !link.isEmpty();
  }

  /** @return every event in the calendar, or empty if it can't be read, which is not the same as having no events */
  public Optional<List<OfficeCalendarEvent>> fetchEvents() {
    for (int attempt = 1; attempt <= MAX_ATTEMPTS; attempt++) {
      try {
        if (attempt > 1) {
          Thread.sleep(retryDelay);
        }
        return Optional.of(OfficeCalendarUtil.parse(fetch()));
      } catch (InterruptedException e) {
        Thread.currentThread().interrupt();
        return Optional.empty();
      } catch (Exception e) {
        log.error("Failed to read the office calendar, attempt {} of {}: {}", attempt, MAX_ATTEMPTS, describe(e));
      }
    }
    return Optional.empty();
  }

  private String fetch() {
    String address = link.regionMatches(true, 0, WEBCAL, 0, WEBCAL.length())
      ? "https://" + link.substring(WEBCAL.length()) : link;
    // As bytes, since Spring reads text as ISO-8859-1 when the answer doesn't name a character set.
    byte[] body = restClient.get().uri(URI.create(address)).retrieve().requiredBody(byte[].class);
    return new String(body, StandardCharsets.UTF_8);
  }

  /** Types and the status only, see the class comment. */
  private static String describe(Exception e) {
    if (e instanceof RestClientResponseException response) {
      return "HTTP " + response.getStatusCode().value();
    }
    String type = e.getClass().getSimpleName();
    return e.getCause() == null ? type : type + " caused by " + e.getCause().getClass().getSimpleName();
  }
}

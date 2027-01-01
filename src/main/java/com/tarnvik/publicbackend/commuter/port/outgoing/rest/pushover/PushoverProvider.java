package com.tarnvik.publicbackend.commuter.port.outgoing.rest.pushover;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonProperty;
import com.tarnvik.publicbackend.commuter.model.commute.CommuteMessage;
import lombok.Builder;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.MediaType;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

import java.net.http.HttpClient;
import java.time.Duration;

@Slf4j
@Component
public class PushoverProvider {
  private static final String BASE_URL = "https://api.pushover.net";

  /** The frontend uses hash routes. */
  private static final String COMMUTE_VIEW_PATH = "/#/admin/commute";

  /** For connecting and for the answer, each. Without it a hanging call would hold on to a scheduler thread. */
  private static final Duration TIMEOUT = Duration.ofSeconds(10);

  private final String apiToken;
  private final String userKey;
  private final String frontendUrl;
  private final RestClient restClient;

  @Autowired
  public PushoverProvider(
      @Value("${app.pushover.api-token}") String apiToken,
      @Value("${app.pushover.user-key}") String userKey,
      @Value("${app.frontend-url}") String frontendUrl) {
    this(apiToken, userKey, frontendUrl, BASE_URL, TIMEOUT);
  }

  PushoverProvider(String apiToken, String userKey, String frontendUrl, String baseUrl, Duration timeout) {
    this.apiToken = apiToken;
    this.userKey = userKey;
    this.frontendUrl = frontendUrl;
    HttpClient httpClient = HttpClient.newBuilder().connectTimeout(timeout).build();
    JdkClientHttpRequestFactory requestFactory = new JdkClientHttpRequestFactory(httpClient);
    requestFactory.setReadTimeout(timeout);
    this.restClient = RestClient.builder().baseUrl(baseUrl).requestFactory(requestFactory).build();
  }

  public void sendDeniedLoginNotification(String email, String name) {
    sendNotification("Nekad inloggning", name + " (" + email + ") nekades åtkomst.");
  }

  public void sendAccessRequestNotification(String name, String email, String message) {
    String body = name + " (" + email + ") ansöker om åtkomst.";
    if (message != null && !message.isBlank()) {
      body += "\n" + message;
    }
    sendNotification("Åtkomstbegäran", body);
  }

  public void sendAiInterpretationErrorNotification(String hashPrefix, int errorCount) {
    sendNotification("AI-tolkningsfel", "Avvikelse (hash: " + hashPrefix + "…) har misslyckats " + errorCount + " gånger. Tolkning låst i 24 timmar.");
  }

  public void sendGtfsPipelineErrorNotification(String phase, String errorMessage) {
    sendNotification("GTFS pipeline error", "Phase: " + phase + "\n" + errorMessage);
  }

  /**
   * Links to the view with the latest reports rather than to this one, which has not been saved yet.
   *
   * @return whether Pushover accepted it, which is not the same as it having reached the phone
   */
  public boolean sendCommuteReport(CommuteMessage message) {
    return send(PushoverRequest.builder().title(message.title()).message(message.text())
      .url(frontendUrl + COMMUTE_VIEW_PATH).urlTitle("Visa rapporterna"));
  }

  /** @return whether Pushover accepted it */
  public boolean sendOfficeWeek(CommuteMessage message) {
    return send(PushoverRequest.builder().title(message.title()).message(message.text()));
  }

  public void sendTestNotification() {
    sendNotification("SL Dashboard test", "Testmeddelande från SL Dashboard.");
  }

  private void sendNotification(String title, String message) {
    send(PushoverRequest.builder().title(title).message(message));
  }

  private boolean send(PushoverRequest.PushoverRequestBuilder request) {
    try {
      PushoverRequest body = request.token(apiToken).user(userKey).build();
      restClient.post()
          .uri("/1/messages.json")
          .contentType(MediaType.APPLICATION_JSON)
          .body(body)
          .retrieve()
          .toBodilessEntity();
      return true;
    } catch (Exception e) {
      log.error("Failed to send Pushover notification: {}", e.getMessage());
      return false;
    }
  }

  @lombok.Value
  @Builder
  @JsonInclude(JsonInclude.Include.NON_NULL)
  private static class PushoverRequest {
    String token;
    String user;
    String title;
    String message;
    String url;
    @JsonProperty("url_title")
    String urlTitle;
  }
}

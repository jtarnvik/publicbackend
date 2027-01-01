package com.tarnvik.publicbackend.commuter.port.outgoing.rest.pushover;

import com.sun.net.httpserver.HttpServer;
import com.tarnvik.publicbackend.commuter.model.commute.CommuteMessage;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import java.io.IOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.time.Duration;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;

/** Against a local server rather than a mock, since the timeout is part of what is tested. */
class PushoverProviderTest {
  private static final CommuteMessage MESSAGE = new CommuteMessage("🟢 Hem: ser bra ut", "Tåg: första\nandra");

  private final AtomicReference<byte[]> received = new AtomicReference<>();
  private HttpServer server;

  @BeforeEach
  void startServer() throws IOException {
    server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
    server.start();
  }

  @AfterEach
  void stopServer() {
    server.stop(0);
  }

  private void answerWith(int status) {
    server.createContext("/1/messages.json", exchange -> {
      received.set(exchange.getRequestBody().readAllBytes());
      exchange.sendResponseHeaders(status, -1);
      exchange.close();
    });
  }

  private PushoverProvider provider(Duration timeout) {
    String baseUrl = "http://" + server.getAddress().getAddress().getHostAddress() + ":" + server.getAddress().getPort();
    return new PushoverProvider("token", "user", "https://example.com", baseUrl, timeout);
  }

  @Test
  void anAcceptedReportArrivesAsWritten() {
    answerWith(200);

    assertThat(provider(Duration.ofSeconds(5)).sendCommuteReport(MESSAGE)).isTrue();

    JsonNode body = new ObjectMapper().readTree(received.get());
    assertThat(body.get("title").asString()).isEqualTo(MESSAGE.title());
    assertThat(body.get("message").asString()).isEqualTo(MESSAGE.text());
    assertThat(body.get("token").asString()).isEqualTo("token");
    assertThat(body.get("user").asString()).isEqualTo("user");
    assertThat(body.get("url").asString()).isEqualTo("https://example.com/#/admin/commute");
    assertThat(body.get("url_title").asString()).isEqualTo("Visa rapporterna");
    assertThat(body.has("priority")).isFalse();
  }

  @Test
  void otherNotificationsHaveNoLink() {
    answerWith(200);

    provider(Duration.ofSeconds(5)).sendTestNotification();

    JsonNode body = new ObjectMapper().readTree(received.get());
    assertThat(body.get("title").asString()).isEqualTo("SL Dashboard test");
    assertThat(body.has("url")).isFalse();
    assertThat(body.has("url_title")).isFalse();
  }

  @Test
  void theOfficeDaysAreSentWithoutALinkToTheReports() {
    answerWith(200);

    assertThat(provider(Duration.ofSeconds(5)).sendOfficeWeek(MESSAGE)).isTrue();

    JsonNode body = new ObjectMapper().readTree(received.get());
    assertThat(body.get("message").asString()).isEqualTo(MESSAGE.text());
    assertThat(body.has("url")).isFalse();
  }

  @Test
  void aRefusedReportIsNotSent() {
    answerWith(400);

    assertThat(provider(Duration.ofSeconds(5)).sendCommuteReport(MESSAGE)).isFalse();
  }

  @Test
  void aServerThatNeverAnswersIsGivenUpOn() {
    server.createContext("/1/messages.json", exchange -> received.set(new byte[0]));

    long start = System.nanoTime();
    boolean sent = provider(Duration.ofMillis(300)).sendCommuteReport(MESSAGE);

    assertThat(sent).isFalse();
    assertThat(received.get()).isNotNull();
    assertThat(Duration.ofNanos(System.nanoTime() - start)).isLessThan(Duration.ofSeconds(4));
  }
}

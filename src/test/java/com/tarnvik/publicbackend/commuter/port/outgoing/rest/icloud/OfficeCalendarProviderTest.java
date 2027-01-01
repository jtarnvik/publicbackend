package com.tarnvik.publicbackend.commuter.port.outgoing.rest.icloud;

import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;

/** Against a local server rather than a mock, since timeouts and redirects are part of what is tested. */
class OfficeCalendarProviderTest {
  private static final String SECRET = "s3cret";
  private static final String PATH = "/published/2/" + SECRET;

  /** What a TLS connection starts with, where plain HTTP would start with the G in GET. */
  private static final int TLS_HANDSHAKE = 0x16;

  private static final String CALENDAR = """
    BEGIN:VCALENDAR
    BEGIN:VEVENT
    DTEND;VALUE=DATE:20270109
    DTSTART;VALUE=DATE:20270108
    SUMMARY:Möte
    END:VEVENT
    END:VCALENDAR
    """;

  private final AtomicInteger requests = new AtomicInteger();
  private final ListAppender<ILoggingEvent> logged = new ListAppender<>();
  private final Logger logger = (Logger) LoggerFactory.getLogger(OfficeCalendarProvider.class);
  private HttpServer server;

  @BeforeEach
  void start() throws IOException {
    logged.start();
    logger.addAppender(logged);
    server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
    server.start();
  }

  @AfterEach
  void stop() {
    server.stop(0);
    logger.detachAppender(logged);
  }

  /** The last answer is repeated. */
  private void answerWith(Answer... answers) {
    server.createContext(PATH, exchange -> {
      Answer answer = answers[Math.min(requests.getAndIncrement(), answers.length - 1)];
      byte[] bytes = answer.body().getBytes(StandardCharsets.UTF_8);
      exchange.getResponseHeaders().add("Content-Type", "text/calendar");
      exchange.sendResponseHeaders(answer.status(), bytes.length == 0 ? -1 : bytes.length);
      exchange.getResponseBody().write(bytes);
      exchange.close();
    });
  }

  private String link() {
    return "http://" + server.getAddress().getAddress().getHostAddress() + ":" + server.getAddress().getPort() + PATH;
  }

  private static OfficeCalendarProvider provider(String link) {
    return new OfficeCalendarProvider(link, Duration.ofMillis(500), Duration.ZERO);
  }

  /** Neither in the messages nor in an exception logged along with them. */
  private void assertFailuresLoggedWithoutTheLink(int failures) {
    assertThat(logged.list).hasSize(failures).allSatisfy(event -> {
      assertThat(event.getFormattedMessage()).doesNotContain(SECRET);
      assertThat(event.getThrowableProxy()).isNull();
    });
  }

  @Test
  void theEventsAreRead() {
    answerWith(new Answer(200, CALENDAR));

    assertThat(provider(link()).fetchEvents()).hasValueSatisfying(events -> {
      assertThat(events).hasSize(1);
      assertThat(events.getFirst().getTitle()).isEqualTo("Möte");
    });
    assertThat(requests).hasValue(1);
    assertThat(logged.list).isEmpty();
  }

  @Test
  void aCalendarWithoutEventsIsReadAndNotAFailure() {
    answerWith(new Answer(200, "BEGIN:VCALENDAR\nEND:VCALENDAR"));

    assertThat(provider(link()).fetchEvents()).hasValueSatisfying(events -> assertThat(events).isEmpty());
  }

  @Test
  void redirectsAreFollowed() {
    answerWith(new Answer(200, CALENDAR));
    server.createContext("/moved", exchange -> {
      exchange.getResponseHeaders().add("Location", link());
      exchange.sendResponseHeaders(302, -1);
      exchange.close();
    });

    assertThat(provider(link().replace(PATH, "/moved")).fetchEvents()).isPresent();
  }

  @Test
  void oneFailureIsTriedAgain() {
    answerWith(new Answer(503, ""), new Answer(200, CALENDAR));

    assertThat(provider(link()).fetchEvents()).isPresent();
    assertFailuresLoggedWithoutTheLink(1);
  }

  @Test
  void anErrorOrSomethingElseThanACalendarIsUnreadable() {
    answerWith(new Answer(404, "No " + SECRET), new Answer(200, "<html>" + SECRET + "</html>"));

    assertThat(provider(link()).fetchEvents()).isEmpty();
    assertThat(requests).hasValue(2);
    assertFailuresLoggedWithoutTheLink(2);
    assertThat(logged.list.getFirst().getFormattedMessage()).contains("HTTP 404");
  }

  @Test
  void aServerThatNeverAnswersIsGivenUpOn() {
    server.createContext(PATH, exchange -> {});

    long start = System.nanoTime();

    assertThat(provider(link()).fetchEvents()).isEmpty();
    assertThat(Duration.ofNanos(System.nanoTime() - start)).isLessThan(Duration.ofSeconds(5));
    assertFailuresLoggedWithoutTheLink(2);
  }

  @Test
  void aServerThatIsGoneOrALinkThatIsNotOneIsUnreadable() {
    String link = link();
    server.stop(0);

    assertThat(provider(link).fetchEvents()).isEmpty();
    assertThat(provider("https://not a link/" + SECRET).fetchEvents()).isEmpty();
    assertFailuresLoggedWithoutTheLink(4);
  }

  @Test
  void webcalIsReadAsHttps() throws Exception {
    try (ServerSocket listener = new ServerSocket(0, 1, InetAddress.getLoopbackAddress())) {
      CompletableFuture<Integer> firstByte = CompletableFuture.supplyAsync(() -> readFirstByte(listener));
      String link = "webcal://" + listener.getInetAddress().getHostAddress() + ":" + listener.getLocalPort() + PATH;

      assertThat(provider(link).fetchEvents()).isEmpty();

      assertThat(firstByte.get(5, TimeUnit.SECONDS)).isEqualTo(TLS_HANDSHAKE);
    }
    assertFailuresLoggedWithoutTheLink(2);
  }

  private static int readFirstByte(ServerSocket listener) {
    try (Socket socket = listener.accept()) {
      return socket.getInputStream().read();
    } catch (IOException e) {
      throw new UncheckedIOException(e);
    }
  }

  @Test
  void withoutALinkItIsNotConfigured() {
    assertThat(provider(" ").isConfigured()).isFalse();
    assertThat(provider(link()).isConfigured()).isTrue();
  }

  private record Answer(int status, String body) {}
}

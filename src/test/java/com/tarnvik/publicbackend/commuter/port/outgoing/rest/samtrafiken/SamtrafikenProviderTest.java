package com.tarnvik.publicbackend.commuter.port.outgoing.rest.samtrafiken;

import com.google.transit.realtime.GtfsRealtime.FeedEntity;
import com.google.transit.realtime.GtfsRealtime.FeedHeader;
import com.google.transit.realtime.GtfsRealtime.FeedMessage;
import com.google.transit.realtime.GtfsRealtime.TripDescriptor;
import com.google.transit.realtime.GtfsRealtime.TripDescriptor.ScheduleRelationship;
import com.google.transit.realtime.GtfsRealtime.TripUpdate;
import com.google.transit.realtime.GtfsRealtime.TripUpdate.StopTimeEvent;
import com.google.transit.realtime.GtfsRealtime.TripUpdate.StopTimeUpdate;
import com.sun.net.httpserver.HttpServer;
import com.tarnvik.publicbackend.commuter.model.gtfs.GtfsTripUpdates;
import org.junit.jupiter.api.Test;

import java.net.InetAddress;
import java.net.InetSocketAddress;

import static org.assertj.core.api.Assertions.assertThat;

class SamtrafikenProviderTest {
  private static FeedEntity entity(String tripId, ScheduleRelationship relationship, Integer delay) {
    TripUpdate.Builder update = TripUpdate.newBuilder()
      .setTrip(TripDescriptor.newBuilder().setTripId(tripId).setScheduleRelationship(relationship));
    if (delay != null) {
      update.addStopTimeUpdate(StopTimeUpdate.newBuilder().setStopSequence(1)
        .setDeparture(StopTimeEvent.newBuilder().setDelay(delay)));
    }
    return FeedEntity.newBuilder().setId(tripId).setTripUpdate(update).build();
  }

  @Test
  void keepsCancelledTripsApartFromMeasuredOnes() throws Exception {
    byte[] feed = FeedMessage.newBuilder()
      .setHeader(FeedHeader.newBuilder().setGtfsRealtimeVersion("2.0"))
      .addEntity(entity("measured", ScheduleRelationship.SCHEDULED, 60))
      .addEntity(entity("silent", ScheduleRelationship.SCHEDULED, null))
      .addEntity(entity("cancelled", ScheduleRelationship.CANCELED, null))
      .build().toByteArray();
    HttpServer server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
    server.createContext("/", exchange -> {
      exchange.sendResponseHeaders(200, feed.length);
      exchange.getResponseBody().write(feed);
      exchange.close();
    });
    server.start();
    try {
      String url = "http://" + server.getAddress().getHostString() + ":" + server.getAddress().getPort() + "/";
      GtfsTripUpdates updates = new SamtrafikenProvider(url, "key", url, url, "key").fetchTripUpdates();

      assertThat(updates.measuredByTripId()).containsOnlyKeys("measured");
      assertThat(updates.cancelledTripIds()).containsExactly("cancelled");
      assertThat(updates.available()).isTrue();
    } finally {
      server.stop(0);
    }
  }
}

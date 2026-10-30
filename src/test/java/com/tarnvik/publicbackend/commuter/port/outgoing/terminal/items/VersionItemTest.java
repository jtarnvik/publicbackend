package com.tarnvik.publicbackend.commuter.port.outgoing.terminal.items;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class VersionItemTest {
  /** The blue heading spans the terminal, whatever its width, and follows a resize. */
  @Test
  void headingLine_isExactlyAsWideAsTheTerminal() {
    assertThat(VersionItem.headingLine(80)).hasSize(80).startsWith(VersionItem.HEADING);
    assertThat(VersionItem.headingLine(200)).hasSize(200).startsWith(VersionItem.HEADING);
  }

  @Test
  void headingLine_narrowerThanTheHeading_isCut() {
    assertThat(VersionItem.headingLine(10)).isEqualTo("SL-Commute");
    assertThat(VersionItem.headingLine(0)).isEmpty();
  }
}

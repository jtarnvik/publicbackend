package com.tarnvik.publicbackend.commuter.model.commute;

/**
 * How the trip looks. <b>Declared from best to worst, and the order is used</b> by {@link #worst}.
 * <p>
 * Unknown ranks as worse than green, since missing data must never read as good news, but as better than
 * yellow and red, since a problem actually seen on one part of the trip matters more than a part nobody can see.
 */
public enum CommuteVerdict {
  GREEN,
  UNKNOWN,
  YELLOW,
  RED;

  public static CommuteVerdict worst(CommuteVerdict first, CommuteVerdict second) {
    return first.compareTo(second) >= 0 ? first : second;
  }
}

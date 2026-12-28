package com.goodcontent.deathsdoor.heartreview;

/** Nonshipping interface implemented only when the required loopback-only fixture hook is installed. */
public interface LocalReviewPublisher {
    boolean deathsdoor$publishReviewOnLoopback(int port);
}

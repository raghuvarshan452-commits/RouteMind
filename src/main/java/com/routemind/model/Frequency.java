package com.routemind.model;

/**
 * Headway-based schedule rule mapped to the {@code frequencies} table
 * (GTFS {@code frequencies.txt}).
 *
 * <p>Stores {@code start_secs} and {@code end_secs} as {@code long} seconds from
 * service-day start to preserve extended GTFS times exceeding {@code 24:00:00}.</p>
 */
public class Frequency {

    private long frequencyPk;
    private long feedId;
    private long tripPk;
    private long startSecs;
    private long endSecs;
    private int headwaySecs;
    private int exactTimes;

    public Frequency() {
    }

    public Frequency(long feedId, long tripPk, long startSecs, long endSecs, int headwaySecs, int exactTimes) {
        this.feedId = feedId;
        this.tripPk = tripPk;
        this.startSecs = startSecs;
        this.endSecs = endSecs;
        this.headwaySecs = headwaySecs;
        this.exactTimes = exactTimes;
    }

    public long getFrequencyPk() {
        return frequencyPk;
    }

    public void setFrequencyPk(long frequencyPk) {
        this.frequencyPk = frequencyPk;
    }

    public long getFeedId() {
        return feedId;
    }

    public void setFeedId(long feedId) {
        this.feedId = feedId;
    }

    public long getTripPk() {
        return tripPk;
    }

    public void setTripPk(long tripPk) {
        this.tripPk = tripPk;
    }

    public long getStartSecs() {
        return startSecs;
    }

    public void setStartSecs(long startSecs) {
        this.startSecs = startSecs;
    }

    public long getEndSecs() {
        return endSecs;
    }

    public void setEndSecs(long endSecs) {
        this.endSecs = endSecs;
    }

    public int getHeadwaySecs() {
        return headwaySecs;
    }

    public void setHeadwaySecs(int headwaySecs) {
        this.headwaySecs = headwaySecs;
    }

    public int getExactTimes() {
        return exactTimes;
    }

    public void setExactTimes(int exactTimes) {
        this.exactTimes = exactTimes;
    }
}

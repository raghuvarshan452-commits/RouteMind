package com.routemind.model;

/**
 * Scheduled stop event within a trip, mapped to the {@code stop_times} table.
 *
 * <p>Arrival and departure times are stored as {@code long} seconds from
 * service-day start to safely represent GTFS times exceeding {@code 24:00:00}
 * (such as {@code 25:15:00}), while preserving the original raw GTFS strings.</p>
 */
public class StopTime {

    private long stopTimePk;
    private long feedId;
    private long tripPk;
    private long stopPk;
    private int stopSequence;
    private long arrivalSecs;
    private long departureSecs;
    private String arrivalTimeRaw;
    private String departureTimeRaw;
    private Integer timepoint;

    public StopTime() {
    }

    public StopTime(long feedId, long tripPk, long stopPk, int stopSequence,
                    long arrivalSecs, long departureSecs,
                    String arrivalTimeRaw, String departureTimeRaw) {
        this.feedId = feedId;
        this.tripPk = tripPk;
        this.stopPk = stopPk;
        this.stopSequence = stopSequence;
        this.arrivalSecs = arrivalSecs;
        this.departureSecs = departureSecs;
        this.arrivalTimeRaw = arrivalTimeRaw;
        this.departureTimeRaw = departureTimeRaw;
    }

    public long getStopTimePk() {
        return stopTimePk;
    }

    public void setStopTimePk(long stopTimePk) {
        this.stopTimePk = stopTimePk;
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

    public long getStopPk() {
        return stopPk;
    }

    public void setStopPk(long stopPk) {
        this.stopPk = stopPk;
    }

    public int getStopSequence() {
        return stopSequence;
    }

    public void setStopSequence(int stopSequence) {
        this.stopSequence = stopSequence;
    }

    public long getArrivalSecs() {
        return arrivalSecs;
    }

    public void setArrivalSecs(long arrivalSecs) {
        this.arrivalSecs = arrivalSecs;
    }

    public long getDepartureSecs() {
        return departureSecs;
    }

    public void setDepartureSecs(long departureSecs) {
        this.departureSecs = departureSecs;
    }

    public String getArrivalTimeRaw() {
        return arrivalTimeRaw;
    }

    public void setArrivalTimeRaw(String arrivalTimeRaw) {
        this.arrivalTimeRaw = arrivalTimeRaw;
    }

    public String getDepartureTimeRaw() {
        return departureTimeRaw;
    }

    public void setDepartureTimeRaw(String departureTimeRaw) {
        this.departureTimeRaw = departureTimeRaw;
    }

    public Integer getTimepoint() {
        return timepoint;
    }

    public void setTimepoint(Integer timepoint) {
        this.timepoint = timepoint;
    }
}

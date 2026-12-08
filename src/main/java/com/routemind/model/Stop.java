package com.routemind.model;

/**
 * Feed-scoped public transport stop or station mapped to the {@code stops} table.
 */
public class Stop {

    private long stopPk;
    private long feedId;
    private String gtfsStopId;
    private String stopCode;
    private String stopName;
    private String stopDesc;
    private double stopLat;
    private double stopLon;
    private String zoneId;
    private int locationType;
    private String parentStationGtfsId;

    public Stop() {
    }

    public Stop(long feedId, String gtfsStopId, String stopName,
                double stopLat, double stopLon, int locationType) {
        this.feedId = feedId;
        this.gtfsStopId = gtfsStopId;
        this.stopName = stopName;
        this.stopLat = stopLat;
        this.stopLon = stopLon;
        this.locationType = locationType;
    }

    public long getStopPk() {
        return stopPk;
    }

    public void setStopPk(long stopPk) {
        this.stopPk = stopPk;
    }

    public long getFeedId() {
        return feedId;
    }

    public void setFeedId(long feedId) {
        this.feedId = feedId;
    }

    public String getGtfsStopId() {
        return gtfsStopId;
    }

    public void setGtfsStopId(String gtfsStopId) {
        this.gtfsStopId = gtfsStopId;
    }

    public String getStopCode() {
        return stopCode;
    }

    public void setStopCode(String stopCode) {
        this.stopCode = stopCode;
    }

    public String getStopName() {
        return stopName;
    }

    public void setStopName(String stopName) {
        this.stopName = stopName;
    }

    public String getStopDesc() {
        return stopDesc;
    }

    public void setStopDesc(String stopDesc) {
        this.stopDesc = stopDesc;
    }

    public double getStopLat() {
        return stopLat;
    }

    public void setStopLat(double stopLat) {
        this.stopLat = stopLat;
    }

    public double getStopLon() {
        return stopLon;
    }

    public void setStopLon(double stopLon) {
        this.stopLon = stopLon;
    }

    public String getZoneId() {
        return zoneId;
    }

    public void setZoneId(String zoneId) {
        this.zoneId = zoneId;
    }

    public int getLocationType() {
        return locationType;
    }

    public void setLocationType(int locationType) {
        this.locationType = locationType;
    }

    public String getParentStationGtfsId() {
        return parentStationGtfsId;
    }

    public void setParentStationGtfsId(String parentStationGtfsId) {
        this.parentStationGtfsId = parentStationGtfsId;
    }
}

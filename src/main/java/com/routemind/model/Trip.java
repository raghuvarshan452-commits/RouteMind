package com.routemind.model;

/**
 * Feed-scoped transit trip entity mapped to the {@code trips} table.
 */
public class Trip {

    private long tripPk;
    private long feedId;
    private long routePk;
    private Long calendarPk;
    private String gtfsTripId;
    private String gtfsServiceId;
    private Integer directionId;
    private String shapeId;
    private String tripHeadsign;
    private String tripShortName;
    private Integer wheelchairAccessible;

    public Trip() {
    }

    public Trip(long feedId, long routePk, Long calendarPk,
                String gtfsTripId, String gtfsServiceId, String tripHeadsign) {
        this.feedId = feedId;
        this.routePk = routePk;
        this.calendarPk = calendarPk;
        this.gtfsTripId = gtfsTripId;
        this.gtfsServiceId = gtfsServiceId;
        this.tripHeadsign = tripHeadsign;
    }

    public long getTripPk() {
        return tripPk;
    }

    public void setTripPk(long tripPk) {
        this.tripPk = tripPk;
    }

    public long getFeedId() {
        return feedId;
    }

    public void setFeedId(long feedId) {
        this.feedId = feedId;
    }

    public long getRoutePk() {
        return routePk;
    }

    public void setRoutePk(long routePk) {
        this.routePk = routePk;
    }

    public Long getCalendarPk() {
        return calendarPk;
    }

    public void setCalendarPk(Long calendarPk) {
        this.calendarPk = calendarPk;
    }

    public String getGtfsTripId() {
        return gtfsTripId;
    }

    public void setGtfsTripId(String gtfsTripId) {
        this.gtfsTripId = gtfsTripId;
    }

    public String getGtfsServiceId() {
        return gtfsServiceId;
    }

    public void setGtfsServiceId(String gtfsServiceId) {
        this.gtfsServiceId = gtfsServiceId;
    }

    public Integer getDirectionId() {
        return directionId;
    }

    public void setDirectionId(Integer directionId) {
        this.directionId = directionId;
    }

    public String getShapeId() {
        return shapeId;
    }

    public void setShapeId(String shapeId) {
        this.shapeId = shapeId;
    }

    public String getTripHeadsign() {
        return tripHeadsign;
    }

    public void setTripHeadsign(String tripHeadsign) {
        this.tripHeadsign = tripHeadsign;
    }

    public String getTripShortName() {
        return tripShortName;
    }

    public void setTripShortName(String tripShortName) {
        this.tripShortName = tripShortName;
    }

    public Integer getWheelchairAccessible() {
        return wheelchairAccessible;
    }

    public void setWheelchairAccessible(Integer wheelchairAccessible) {
        this.wheelchairAccessible = wheelchairAccessible;
    }
}

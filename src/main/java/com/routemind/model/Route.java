package com.routemind.model;

/**
 * Feed-scoped transit route entity mapped to the {@code routes} table.
 */
public class Route {

    private long routePk;
    private long feedId;
    private long agencyPk;
    private String gtfsRouteId;
    private String routeShortName;
    private String routeLongName;
    private int routeType;
    private TransportMode transportMode;
    private String routeColor;
    private String routeTextColor;

    public Route() {
    }

    public Route(long feedId, long agencyPk, String gtfsRouteId,
                 String routeShortName, String routeLongName,
                 int routeType, TransportMode transportMode) {
        this.feedId = feedId;
        this.agencyPk = agencyPk;
        this.gtfsRouteId = gtfsRouteId;
        this.routeShortName = routeShortName;
        this.routeLongName = routeLongName;
        this.routeType = routeType;
        this.transportMode = transportMode;
    }

    public long getRoutePk() {
        return routePk;
    }

    public void setRoutePk(long routePk) {
        this.routePk = routePk;
    }

    public long getFeedId() {
        return feedId;
    }

    public void setFeedId(long feedId) {
        this.feedId = feedId;
    }

    public long getAgencyPk() {
        return agencyPk;
    }

    public void setAgencyPk(long agencyPk) {
        this.agencyPk = agencyPk;
    }

    public String getGtfsRouteId() {
        return gtfsRouteId;
    }

    public void setGtfsRouteId(String gtfsRouteId) {
        this.gtfsRouteId = gtfsRouteId;
    }

    public String getRouteShortName() {
        return routeShortName;
    }

    public void setRouteShortName(String routeShortName) {
        this.routeShortName = routeShortName;
    }

    public String getRouteLongName() {
        return routeLongName;
    }

    public void setRouteLongName(String routeLongName) {
        this.routeLongName = routeLongName;
    }

    public int getRouteType() {
        return routeType;
    }

    public void setRouteType(int routeType) {
        this.routeType = routeType;
    }

    public TransportMode getTransportMode() {
        return transportMode;
    }

    public void setTransportMode(TransportMode transportMode) {
        this.transportMode = transportMode;
    }

    public String getRouteColor() {
        return routeColor;
    }

    public void setRouteColor(String routeColor) {
        this.routeColor = routeColor;
    }

    public String getRouteTextColor() {
        return routeTextColor;
    }

    public void setRouteTextColor(String routeTextColor) {
        this.routeTextColor = routeTextColor;
    }
}

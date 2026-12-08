package com.routemind.model;

/**
 * Feed-scoped transit agency entity mapped to the {@code agencies} table.
 */
public class Agency {

    private long agencyPk;
    private long feedId;
    private String gtfsAgencyId;
    private String agencyName;
    private String agencyUrl;
    private String agencyTimezone;
    private String agencyLang;

    public Agency() {
    }

    public Agency(long feedId, String gtfsAgencyId, String agencyName,
                  String agencyUrl, String agencyTimezone, String agencyLang) {
        this.feedId = feedId;
        this.gtfsAgencyId = gtfsAgencyId;
        this.agencyName = agencyName;
        this.agencyUrl = agencyUrl;
        this.agencyTimezone = agencyTimezone;
        this.agencyLang = agencyLang;
    }

    public long getAgencyPk() {
        return agencyPk;
    }

    public void setAgencyPk(long agencyPk) {
        this.agencyPk = agencyPk;
    }

    public long getFeedId() {
        return feedId;
    }

    public void setFeedId(long feedId) {
        this.feedId = feedId;
    }

    public String getGtfsAgencyId() {
        return gtfsAgencyId;
    }

    public void setGtfsAgencyId(String gtfsAgencyId) {
        this.gtfsAgencyId = gtfsAgencyId;
    }

    public String getAgencyName() {
        return agencyName;
    }

    public void setAgencyName(String agencyName) {
        this.agencyName = agencyName;
    }

    public String getAgencyUrl() {
        return agencyUrl;
    }

    public void setAgencyUrl(String agencyUrl) {
        this.agencyUrl = agencyUrl;
    }

    public String getAgencyTimezone() {
        return agencyTimezone;
    }

    public void setAgencyTimezone(String agencyTimezone) {
        this.agencyTimezone = agencyTimezone;
    }

    public String getAgencyLang() {
        return agencyLang;
    }

    public void setAgencyLang(String agencyLang) {
        this.agencyLang = agencyLang;
    }
}

package com.routemind.model;

import java.time.LocalDate;
import java.time.LocalDateTime;

/**
 * Journey search history record mapped to the {@code journey_history} table.
 */
public class JourneyHistory {

    private long historyId;
    private Long userId;
    private long originStopPk;
    private long destinationStopPk;
    private String optimizationCriterion;
    private String selectedModes;
    private LocalDate serviceDate;
    private long departureSecs;
    private boolean resultFound;
    private LocalDateTime searchedAt;

    public JourneyHistory() {
    }

    public JourneyHistory(Long userId, long originStopPk, long destinationStopPk,
                          String optimizationCriterion, String selectedModes,
                          LocalDate serviceDate, long departureSecs, boolean resultFound) {
        this.userId = userId;
        this.originStopPk = originStopPk;
        this.destinationStopPk = destinationStopPk;
        this.optimizationCriterion = optimizationCriterion;
        this.selectedModes = selectedModes;
        this.serviceDate = serviceDate;
        this.departureSecs = departureSecs;
        this.resultFound = resultFound;
    }

    public long getHistoryId() {
        return historyId;
    }

    public void setHistoryId(long historyId) {
        this.historyId = historyId;
    }

    public Long getUserId() {
        return userId;
    }

    public void setUserId(Long userId) {
        this.userId = userId;
    }

    public long getOriginStopPk() {
        return originStopPk;
    }

    public void setOriginStopPk(long originStopPk) {
        this.originStopPk = originStopPk;
    }

    public long getDestinationStopPk() {
        return destinationStopPk;
    }

    public void setDestinationStopPk(long destinationStopPk) {
        this.destinationStopPk = destinationStopPk;
    }

    public String getOptimizationCriterion() {
        return optimizationCriterion;
    }

    public void setOptimizationCriterion(String optimizationCriterion) {
        this.optimizationCriterion = optimizationCriterion;
    }

    public String getSelectedModes() {
        return selectedModes;
    }

    public void setSelectedModes(String selectedModes) {
        this.selectedModes = selectedModes;
    }

    public LocalDate getServiceDate() {
        return serviceDate;
    }

    public void setServiceDate(LocalDate serviceDate) {
        this.serviceDate = serviceDate;
    }

    public long getDepartureSecs() {
        return departureSecs;
    }

    public void setDepartureSecs(long departureSecs) {
        this.departureSecs = departureSecs;
    }

    public boolean isResultFound() {
        return resultFound;
    }

    public void setResultFound(boolean resultFound) {
        this.resultFound = resultFound;
    }

    public LocalDateTime getSearchedAt() {
        return searchedAt;
    }

    public void setSearchedAt(LocalDateTime searchedAt) {
        this.searchedAt = searchedAt;
    }
}

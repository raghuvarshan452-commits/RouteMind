package com.routemind.planner;

import com.routemind.graph.EdgeType;
import com.routemind.model.TransportMode;

/**
 * Single passenger-facing leg of a planned multimodal journey.
 *
 * <p>Vehicle legs consolidate consecutive stops along the same trip, whereas
 * walking and transfer legs are represented separately with explicit
 * verification classifications.</p>
 */
public final class JourneyLeg {

    private final int sequenceNumber;
    private final EdgeType edgeType;
    private final TransportMode transportMode;
    private final Long routePk;
    private final String routeShortName;
    private final String routeLongName;
    private final Long tripPk;
    private final String tripIdentifier;
    private final long boardingStopPk;
    private final String boardingStopName;
    private final long alightingStopPk;
    private final String alightingStopName;
    private final int stopCount;
    private final long departureSeconds;
    private final long arrivalSeconds;
    private final long waitingSeconds;
    private final long travelDurationSeconds;
    private final double distanceMeters;
    private final String transferDetails;
    private final String verificationLevel;
    private final Integer transferType;
    private final boolean frequencyBased;

    public JourneyLeg(int sequenceNumber, EdgeType edgeType, TransportMode transportMode,
                      Long routePk, String routeShortName, String routeLongName,
                      Long tripPk, String tripIdentifier,
                      long boardingStopPk, String boardingStopName,
                      long alightingStopPk, String alightingStopName,
                      int stopCount, long departureSeconds, long arrivalSeconds,
                      long waitingSeconds, long travelDurationSeconds, double distanceMeters,
                      String transferDetails, String verificationLevel,
                      Integer transferType, boolean frequencyBased) {
        this.sequenceNumber = sequenceNumber;
        this.edgeType = edgeType;
        this.transportMode = transportMode;
        this.routePk = routePk;
        this.routeShortName = routeShortName;
        this.routeLongName = routeLongName;
        this.tripPk = tripPk;
        this.tripIdentifier = tripIdentifier;
        this.boardingStopPk = boardingStopPk;
        this.boardingStopName = boardingStopName;
        this.alightingStopPk = alightingStopPk;
        this.alightingStopName = alightingStopName;
        this.stopCount = stopCount;
        this.departureSeconds = departureSeconds;
        this.arrivalSeconds = arrivalSeconds;
        this.waitingSeconds = waitingSeconds;
        this.travelDurationSeconds = travelDurationSeconds;
        this.distanceMeters = distanceMeters;
        this.transferDetails = transferDetails;
        this.verificationLevel = verificationLevel;
        this.transferType = transferType;
        this.frequencyBased = frequencyBased;
    }

    public int getSequenceNumber() {
        return sequenceNumber;
    }

    public EdgeType getEdgeType() {
        return edgeType;
    }

    public boolean isVehicleLeg() {
        return edgeType == EdgeType.RIDE;
    }

    public boolean isWalkingOrTransferLeg() {
        return edgeType != EdgeType.RIDE;
    }

    public TransportMode getTransportMode() {
        return transportMode;
    }

    public Long getRoutePk() {
        return routePk;
    }

    public String getRouteShortName() {
        return routeShortName;
    }

    public String getRouteLongName() {
        return routeLongName;
    }

    public Long getTripPk() {
        return tripPk;
    }

    public String getTripIdentifier() {
        return tripIdentifier;
    }

    public long getBoardingStopPk() {
        return boardingStopPk;
    }

    public String getBoardingStopName() {
        return boardingStopName;
    }

    public long getAlightingStopPk() {
        return alightingStopPk;
    }

    public String getAlightingStopName() {
        return alightingStopName;
    }

    public int getStopCount() {
        return stopCount;
    }

    public long getDepartureSeconds() {
        return departureSeconds;
    }

    public long getArrivalSeconds() {
        return arrivalSeconds;
    }

    public long getWaitingSeconds() {
        return waitingSeconds;
    }

    public long getTravelDurationSeconds() {
        return travelDurationSeconds;
    }

    public double getDistanceMeters() {
        return distanceMeters;
    }

    public String getTransferDetails() {
        return transferDetails;
    }

    public String getVerificationLevel() {
        return verificationLevel;
    }

    public Integer getTransferType() {
        return transferType;
    }

    public boolean isFrequencyBased() {
        return frequencyBased;
    }
}

package com.routemind.planner;

import com.routemind.algorithm.ScheduleContext;
import com.routemind.database.DBConnection;
import com.routemind.graph.GraphBuilder;
import com.routemind.graph.TransportGraph;
import com.routemind.graph.repository.GraphRepository;
import com.routemind.planner.service.JourneyPlanningService;
import com.routemind.utils.GtfsTimeUtils;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.time.LocalDate;

/**
 * Programmatic facade and CLI demonstration entry point for Stage 6 multimodal
 * journey planning (non-GUI).
 *
 * <p>CLI Usage:</p>
 * <pre>
 * mvn exec:java -Dexec.mainClass="com.routemind.planner.JourneyPlanner" \
 *   -Dexec.args="&lt;sourceStopPk&gt; &lt;destStopPk&gt; &lt;YYYY-MM-DD&gt; &lt;HH:MM:SS&gt; [ALL_MODES|BUS_ONLY|METRO_ONLY|...]"
 * </pre>
 */
public class JourneyPlanner {

    private static final Logger LOGGER = LoggerFactory.getLogger(JourneyPlanner.class);

    private final JourneyPlanningService planningService;

    public JourneyPlanner(TransportGraph graph, ScheduleContext scheduleContext) {
        this.planningService = new JourneyPlanningService(graph, scheduleContext);
    }

    public JourneyResponse plan(JourneyRequest request) {
        return planningService.planJourney(request);
    }

    /**
     * Formats a {@link JourneyResponse} as human-readable console output.
     */
    public static String formatResponse(JourneyResponse response) {
        StringBuilder sb = new StringBuilder();
        sb.append("============================================================\n");
        sb.append(" RouteMind Multimodal Journey Plan\n");
        sb.append("============================================================\n");
        sb.append("Date: ").append(response.getRequest().getTravelDate())
                .append(" | Requested Departure: ")
                .append(GtfsTimeUtils.fromSeconds(response.getRequest().getDepartureTimeSeconds()))
                .append(" | Modes: ").append(response.getRequest().getAllowedModes())
                .append("\nStatus: ").append(response.getStatusMessage())
                .append(" (").append(response.getPlanningDurationMs()).append(" ms)\n\n");

        int idx = 1;
        for (JourneyOption option : response.getOptions()) {
            JourneySummary sum = option.getSummary();
            sb.append(String.format("--- Option %d [%s] ---%n", idx++, option.getOptionLabel()));
            sb.append(String.format("Depart: %s | Arrive: %s | Total: %d min | Ride: %d min | Wait: %d min | Walk: %d min | Transfers: %d | Modes: %s%n",
                    GtfsTimeUtils.fromSeconds(sum.getDepartureSeconds()),
                    GtfsTimeUtils.fromSeconds(sum.getArrivalSeconds()),
                    sum.getTotalJourneySeconds() / 60,
                    sum.getTotalTravelSeconds() / 60,
                    sum.getTotalWaitingSeconds() / 60,
                    sum.getTotalWalkingSeconds() / 60,
                    sum.getTotalTransfers(),
                    sum.getTransportModesUsed()));
            if (sum.getEstimatedDistanceMeters() != null) {
                sb.append(String.format("Estimated Distance: %.2f km%n", sum.getEstimatedDistanceMeters() / 1000.0));
            }
            sb.append("Fare: ").append(sum.getFareStatusNote()).append('\n');

            for (JourneyLeg leg : option.getLegs()) {
                if (leg.isVehicleLeg()) {
                    sb.append(String.format("  %d. [%s] Route %s (%s) | %s -> %s | %s -> %s (wait %ds, %d stop(s))%s%n",
                            leg.getSequenceNumber(),
                            leg.getTransportMode(),
                            leg.getRouteShortName(),
                            leg.getTripIdentifier(),
                            leg.getBoardingStopName(),
                            leg.getAlightingStopName(),
                            GtfsTimeUtils.fromSeconds(leg.getDepartureSeconds()),
                            GtfsTimeUtils.fromSeconds(leg.getArrivalSeconds()),
                            leg.getWaitingSeconds(),
                            leg.getStopCount(),
                            leg.isFrequencyBased() ? " [Frequency-based estimate]" : ""));
                } else {
                    sb.append(String.format("  %d. [TRANSFER: %s] %s -> %s | %s -> %s (%ds) [%s]%n",
                            leg.getSequenceNumber(),
                            leg.getVerificationLevel(),
                            leg.getBoardingStopName(),
                            leg.getAlightingStopName(),
                            GtfsTimeUtils.fromSeconds(leg.getDepartureSeconds()),
                            GtfsTimeUtils.fromSeconds(leg.getArrivalSeconds()),
                            leg.getTravelDurationSeconds(),
                            leg.getTransferDetails()));
                }
            }
            sb.append('\n');
        }
        return sb.toString();
    }

    public static void main(String[] args) {
        if (args.length < 4) {
            System.out.println("Usage: JourneyPlanner <sourceStopPk> <destStopPk> <YYYY-MM-DD> <HH:MM:SS> [MODE_FILTER]");
            return;
        }
        try {
            long sourcePk = Long.parseLong(args[0]);
            long destPk = Long.parseLong(args[1]);
            LocalDate date = LocalDate.parse(args[2]);
            long depSecs = GtfsTimeUtils.toSeconds(args[3]);
            TransportModeFilter filter = (args.length >= 5)
                    ? TransportModeFilter.valueOf(args[4].trim().toUpperCase())
                    : TransportModeFilter.ALL_MODES;

            DBConnection dbConnection = new DBConnection();
            GraphRepository repo = new GraphRepository(dbConnection);
            GraphBuilder.BuildResult built = new GraphBuilder(repo).buildFromDatabase();
            ScheduleContext scheduleContext = ScheduleContext.fromDatabase(dbConnection);

            JourneyPlanner planner = new JourneyPlanner(built.graph(), scheduleContext);
            JourneyRequest request = JourneyRequest.builder(sourcePk, destPk, date, depSecs)
                    .modeFilter(filter)
                    .build();

            JourneyResponse response = planner.plan(request);
            System.out.println(formatResponse(response));
        } catch (Exception ex) {
            LOGGER.error("JourneyPlanner CLI failed: {}", ex.getMessage(), ex);
            System.err.println("Error: " + ex.getMessage());
        }
    }
}

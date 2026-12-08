# RouteMind — Java Swing GUI Architecture (Stage 7)

## 1. Overview

The `com.routemind.gui` layer implements a clean, light-themed enterprise Java Swing desktop application built strictly on standard JDK 17 Swing (`javax.swing`) and `BorderLayout`/`CardLayout` containers—zero web frameworks, zero JavaFX, and zero routing logic inside UI panels.

```mermaid
flowchart TD
    APP["RouteMindApplication<br/>EventQueue.invokeLater() + SwingWorker Bootstrap"] --> FRAME["MainFrame<br/>BorderLayout + CardLayout"]
    FRAME --> SIDE["Sidebar (Dark Navy)"]
    FRAME --> HDR["HeaderPanel (StatusIndicators)"]
    FRAME --> DASH["DashboardPanel (Live Metrics)"]
    FRAME --> PLAN["JourneyPlannerPanel<br/>StopSearchField, TransportModeSelector,<br/>JourneyResultsPanel, JourneyDetailsPanel"]
    FRAME --> VIS["TransportGraphPanel (Stage 8 Java2D)"]
    FRAME --> STAT["NetworkStatisticsPanel"]
    FRAME --> SET["SettingsPanel"]
    PLAN <-->|"Highlight Journey / Set Source-Dest"| VIS
    PLAN -->|"SwingWorker"| SVC["JourneyPlanningService (Stage 6)"]
```

---

## 2. Threading & Error Handling

- **EDT Discipline & Concurrency Safety:** `RouteMindApplication.loadBackendAsync()`, `JourneyPlannerPanel.executeSearchAsync()`, and `TransportGraphPanel.setTransportGraph()` execute off the Swing EDT via `SwingWorker`. `RouteMindApplication.ReloadCoordinator` prevents simultaneous overlapping reloads, cancels superseded workers, ignores stale generation completions, and always restores loading indicators in `finally`.
- **Credential-Safe Error Handling:** `RouteMindApplication.sanitizeErrorMessage(...)` redacts password fragments before logging or displaying error dialogs. Missing selected route edges are surfaced cleanly in the `TransportGraphPanel` inspector without fabricating connections.

---

## 3. Launch Command

```bash
mvn clean package
mvn exec:java -Dexec.mainClass="com.routemind.gui.RouteMindApplication" -Dexec.jvmArgs="-Xmx2g"
```

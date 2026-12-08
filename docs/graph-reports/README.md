# Graph Build Reports

`graph-build-report.md` is generated automatically when `com.routemind.graph.GraphBuilder` runs against a populated MySQL 8 `routemind_db` containing `COMPLETED` and `is_active = 1` GTFS feeds.

Run:
```bash
mvn exec:java -Dexec.mainClass="com.routemind.graph.GraphBuilder"
```

No fabricated statistics are committed here prior to live MySQL graph construction.

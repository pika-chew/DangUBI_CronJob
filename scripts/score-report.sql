-- scoreJob 결과 확인용 조회. scripts/run-score-demo.sh가 마지막에 실행한다.

-- 차량별 최신 리포트
SELECT r.vehicle_id                                      AS vehicle,
       ROUND(r.score::numeric, 2)                        AS score,
       ROUND(r.penalty::numeric, 2)                      AS penalty,
       ROUND(r.score_change::numeric, 2)                 AS score_change,
       r.window_segment_count                            AS segments,
       ROUND(r.window_distance_m / 1000.0, 1)            AS window_km,
       ROUND(r.today_distance_m / 1000.0, 1)             AS today_km,
       ROUND(r.today_overspeed_km::numeric, 2)           AS today_overspeed_km,
       r.today_accel_count                               AS today_accel,
       r.today_brake_count                               AS today_brake,
       r.today_turn_count                                AS today_turn,
       r.report_date
FROM vehicle_score_report r
WHERE r.id IN (SELECT MAX(id) FROM vehicle_score_report GROUP BY vehicle_id)
ORDER BY r.vehicle_id;

-- 차량별 구간 (닫힌 구간만)
SELECT vehicle_id                                        AS vehicle,
       sequence_no                                       AS seq,
       ROUND(distance_m / 1000.0, 1)                     AS km,
       ROUND(overspeed_km::numeric, 2)                   AS overspeed_km,
       accel_count                                       AS accel,
       brake_count                                       AS brake,
       turn_count                                        AS turn,
       ROUND(penalty::numeric, 2)                        AS penalty,
       ROUND(GREATEST(0, 100 - penalty)::numeric, 2)     AS segment_score
FROM score_segment
ORDER BY vehicle_id, sequence_no;

-- 차량별 개별 운전 이벤트 수와 과속거리 (driving_event).
-- metric_* 는 trip_score_metric 합계다. 종류별 수와 과속거리가 같아야 한다 (docs/score-spec.md 4장 불변식).
SELECT e.vehicle_id                                      AS vehicle,
       COUNT(*) FILTER (WHERE e.event_type = 'ACCEL')    AS accel,
       COUNT(*) FILTER (WHERE e.event_type = 'BRAKE')    AS brake,
       COUNT(*) FILTER (WHERE e.event_type = 'TURN')     AS turn,
       COUNT(*) FILTER (WHERE e.event_type = 'OVERSPEED') AS overspeed_events,
       ROUND(SUM(e.overspeed_km)::numeric, 2)            AS overspeed_km,
       m.accel                                           AS metric_accel,
       m.brake                                           AS metric_brake,
       m.turn                                            AS metric_turn,
       ROUND(m.overspeed_km::numeric, 2)                 AS metric_overspeed_km
FROM driving_event e
JOIN (SELECT vehicle_id,
             SUM(accel_count)  AS accel,
             SUM(brake_count)  AS brake,
             SUM(turn_count)   AS turn,
             SUM(overspeed_km) AS overspeed_km
      FROM trip_score_metric
      GROUP BY vehicle_id) m ON m.vehicle_id = e.vehicle_id
GROUP BY e.vehicle_id, m.accel, m.brake, m.turn, m.overspeed_km
ORDER BY e.vehicle_id;

-- 발행 대기 중인 이벤트: 리포트 이벤트는 행마다, trip 이벤트는 종류별 개수만
SELECT id, aggregate_id AS report_id, event_type, payload, status
FROM outbox
WHERE aggregate_type = 'VEHICLE_SCORE_REPORT'
ORDER BY id;

SELECT event_type, status, COUNT(*) AS rows, SUM((payload::json ->> 'eventCount')::int) AS events
FROM outbox
WHERE aggregate_type = 'TRIP'
GROUP BY event_type, status
ORDER BY event_type;

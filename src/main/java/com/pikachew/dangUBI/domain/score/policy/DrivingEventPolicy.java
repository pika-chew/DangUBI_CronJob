package com.pikachew.dangUBI.domain.score.policy;

import static com.pikachew.dangUBI.common.consts.ScoreStaticValues.SCORE_ACCEL_MASK;
import static com.pikachew.dangUBI.common.consts.ScoreStaticValues.SCORE_BRAKE_MASK;
import static com.pikachew.dangUBI.common.consts.ScoreStaticValues.SCORE_MICROTRIP_INTERVAL_SECONDS;
import static com.pikachew.dangUBI.common.consts.ScoreStaticValues.SCORE_OVERSPEED_MASK;
import static com.pikachew.dangUBI.common.consts.ScoreStaticValues.SCORE_SECONDS_PER_HOUR;
import static com.pikachew.dangUBI.common.consts.ScoreStaticValues.SCORE_TURN_MASK;
import static com.pikachew.dangUBI.common.consts.TimeStaticValues.SERVICE_ZONE;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import com.pikachew.dangUBI.domain.score.entity.DrivingEventType;
import com.pikachew.dangUBI.domain.score.model.DetectedDrivingEvent;
import com.pikachew.dangUBI.domain.score.model.DrivingEventCounts;
import com.pikachew.dangUBI.domain.score.model.DrivingEventResult;
import com.pikachew.dangUBI.domain.trip.entity.TripMicrotrip;

/**
 * trip 하나의 microtrip에서 이벤트를 판정하고 센다 (docs/score-spec.md 3·4장).
 *
 * - 묶음 안의 비트가 하나라도 켜지면 그 묶음의 이벤트다.
 * - 같은 묶음이 켜진 microtrip이 이어지고 앞 건과의 clt 간격이 maneuverGap 이하면 한 번의 기동으로 센다.
 *   사이에 묶음이 꺼진 주기나 em이 없는 주기가 있으면 끊긴다.
 * - 과속거리는 과속 비트가 켜진 주기마다 sp(km/h) × 전송 주기를 더한다. sp가 없는 주기는 뺀다.
 * - em이 없는 주기는 평가하지 않는다.
 *
 * 같은 순회에서 개별 이벤트도 만든다. 기동은 시작 판정이 센 횟수와 1:1이고, 같은 묶음이 이어지는 동안의 마지막 microtrip이 끝이다.
 * 과속도 같은 연속 규칙으로 한 이벤트로 묶고 주기마다의 과속거리를 더한다. sp가 없는 주기도 거리 0으로 이벤트에 포함한다.
 */
public final class DrivingEventPolicy {

	private DrivingEventPolicy() {
	}

	public static DrivingEventResult evaluate(List<TripMicrotrip> microtrips, Duration maneuverGap) {
		List<TripMicrotrip> sorted = microtrips.stream()
				.sorted(Comparator.comparing(TripMicrotrip::getCollectedAt))
				.toList();

		Map<Integer, DrivingEventCounts> countsByHour = new HashMap<>();
		Map<DrivingEventType, OpenEvent> openEvents = new EnumMap<>(DrivingEventType.class);
		List<DetectedDrivingEvent> events = new ArrayList<>();
		int unevaluated = 0;
		TripMicrotrip previous = null;
		for (TripMicrotrip current : sorted) {
			if (current.getEventMask() == null) {
				unevaluated++;
				closeAll(openEvents, events);
				previous = current;
				continue;
			}
			int hour = kstHour(current.getCollectedAt());
			DrivingEventCounts counts = new DrivingEventCounts(
					overspeedKm(current),
					startsManeuver(previous, current, SCORE_ACCEL_MASK, maneuverGap) ? 1 : 0,
					startsManeuver(previous, current, SCORE_BRAKE_MASK, maneuverGap) ? 1 : 0,
					startsManeuver(previous, current, SCORE_TURN_MASK, maneuverGap) ? 1 : 0);
			if (!isEmpty(counts)) {
				countsByHour.merge(hour, counts, DrivingEventCounts::plus);
			}
			for (DrivingEventType type : DrivingEventType.values()) {
				track(type, previous, current, maneuverGap, openEvents, events);
			}
			previous = current;
		}
		closeAll(openEvents, events);
		events.sort(Comparator.comparing(DetectedDrivingEvent::startedAt).thenComparing(DetectedDrivingEvent::type));
		return new DrivingEventResult(countsByHour, events, unevaluated);
	}

	/** 새 이벤트면 열린 이벤트를 닫고 새로 열고, 이어지면 끝을 늘리고, 꺼졌으면 닫는다 */
	private static void track(DrivingEventType type, TripMicrotrip previous, TripMicrotrip current, Duration maneuverGap,
			Map<DrivingEventType, OpenEvent> openEvents, List<DetectedDrivingEvent> events) {
		int groupMask = mask(type);
		double km = type == DrivingEventType.OVERSPEED ? overspeedKm(current) : 0;
		if (startsManeuver(previous, current, groupMask, maneuverGap)) {
			close(openEvents.remove(type), events);
			openEvents.put(type, new OpenEvent(type, current, km));
		} else if (isOn(current, groupMask)) {
			openEvents.get(type).extend(current, km);
		} else {
			close(openEvents.remove(type), events);
		}
	}

	private static void closeAll(Map<DrivingEventType, OpenEvent> openEvents, List<DetectedDrivingEvent> events) {
		openEvents.values().forEach(open -> close(open, events));
		openEvents.clear();
	}

	private static void close(OpenEvent open, List<DetectedDrivingEvent> events) {
		if (open != null) {
			events.add(open.toEvent());
		}
	}

	private static int mask(DrivingEventType type) {
		return switch (type) {
			case ACCEL -> SCORE_ACCEL_MASK;
			case BRAKE -> SCORE_BRAKE_MASK;
			case TURN -> SCORE_TURN_MASK;
			case OVERSPEED -> SCORE_OVERSPEED_MASK;
		};
	}

	/** 이 주기에서 묶음이 켜졌고, 바로 앞 주기가 같은 기동이 아니면 새 기동이다 */
	private static boolean startsManeuver(TripMicrotrip previous, TripMicrotrip current, int groupMask, Duration maneuverGap) {
		if (!isOn(current, groupMask)) {
			return false;
		}
		if (previous == null || !isOn(previous, groupMask)) {
			return true;
		}
		return Duration.between(previous.getCollectedAt(), current.getCollectedAt()).compareTo(maneuverGap) > 0;
	}

	private static double overspeedKm(TripMicrotrip microtrip) {
		if (!isOn(microtrip, SCORE_OVERSPEED_MASK) || microtrip.getSpeed() == null) {
			return 0;
		}
		return microtrip.getSpeed() * SCORE_MICROTRIP_INTERVAL_SECONDS / SCORE_SECONDS_PER_HOUR;
	}

	private static boolean isOn(TripMicrotrip microtrip, int groupMask) {
		Short eventMask = microtrip.getEventMask();
		return eventMask != null && (eventMask & groupMask) != 0;
	}

	private static boolean isEmpty(DrivingEventCounts counts) {
		return counts.overspeedKm() == 0 && counts.accelCount() == 0 && counts.brakeCount() == 0 && counts.turnCount() == 0;
	}

	private static int kstHour(Instant instant) {
		return instant.atZone(SERVICE_ZONE).getHour();
	}

	/** 아직 이어질 수 있는 이벤트 */
	private static final class OpenEvent {

		private final DrivingEventType type;
		private final TripMicrotrip first;
		private TripMicrotrip last;
		private double overspeedKm;

		private OpenEvent(DrivingEventType type, TripMicrotrip first, double overspeedKm) {
			this.type = type;
			this.first = first;
			this.last = first;
			this.overspeedKm = overspeedKm;
		}

		private void extend(TripMicrotrip current, double km) {
			last = current;
			overspeedKm += km;
		}

		private DetectedDrivingEvent toEvent() {
			return new DetectedDrivingEvent(type, first, first.getCollectedAt(), last.getCollectedAt(), overspeedKm);
		}

	}

}

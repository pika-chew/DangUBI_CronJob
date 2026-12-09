package com.pikachew.dangUBI.domain.score.entity;

/** 개별 운전 이벤트 종류. 점수의 이벤트 묶음과 같다 (docs/score-spec.md 3장). */
public enum DrivingEventType {

	/** 급가속(급출발 포함) */
	ACCEL,

	/** 급감속(급정지 포함) */
	BRAKE,

	/** 급회전(좌·우회전, 유턴) */
	TURN,

	/** 과속. 거리는 overspeedKm에 담는다 */
	OVERSPEED

}

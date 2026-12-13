// 게임 시간의 초부터 월까지 각 단위가 바뀔 때 받을 알림을 정의한다.
package l1j.server.server.model.gametime;

public interface CTimeListener {
    default void onMonthChanged(CDateTime time) {}
    default void onDayChanged(CDateTime time) {}
    default void onHourChanged(CDateTime time) {}
    default void onMinuteChanged(CDateTime time) {}
    default void onSecondChanged(CDateTime time) {}
}

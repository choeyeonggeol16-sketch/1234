// 현재 시각이 선박 운항 구간에 속하는지 확인하고 다음 전환 시각을 계산한다.
package l1j.server.server.model.world.transport;

record CShipAction(int start, int end) {
    static CShipAction of(int start, int end) { return new CShipAction(start, end); }

    boolean contains(int secondOfDay) { return secondOfDay >= start && secondOfDay < end; }

    int secondsToBoundary(int secondOfDay) {
        if (secondOfDay < start) return start - secondOfDay;
        if (secondOfDay < end) return end - secondOfDay;
        return 86_400 - secondOfDay + start;
    }
}

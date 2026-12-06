package l1j.server.server.model.world.transport;

/** A half-open phase of the existing accelerated game day. */
record CShipAction(int start, int end) {
    static CShipAction of(int start, int end) { return new CShipAction(start, end); }

    boolean contains(int secondOfDay) { return secondOfDay >= start && secondOfDay < end; }

    int secondsToBoundary(int secondOfDay) {
        if (secondOfDay < start) return start - secondOfDay;
        if (secondOfDay < end) return end - secondOfDay;
        return 86_400 - secondOfDay + start;
    }
}

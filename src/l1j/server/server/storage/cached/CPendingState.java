// 저장 대기 중인 변경 상태를 관리한다.
package l1j.server.server.storage.cached;

public abstract class CPendingState {
    public long version;
    public long savedVersion;
    public long dueAt;
    public int failureCount;
    public boolean queued;
    public boolean writing;
    public boolean urgent;
    public CPendingState readyPrev;
    public CPendingState readyNext;
    public long readyOrder;
    public byte readyBucket;
    public int readyFirstOwner;
    public int readySecondOwner;
    public int readyItemId;
}

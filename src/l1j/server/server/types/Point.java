// 평면 좌표 사이의 거리와 방향을 계산한다.
package l1j.server.server.types;

public class Point {

	public static final int SCREEN_RADIUS = 22;

	protected int _x = 0;
	protected int _y = 0;

	public Point() {  }

	public Point(int x, int y) {
		_x = x;
		_y = y;
	}

	public Point(Point pt) {
		_x = pt._x;
		_y = pt._y;
	}

	public int getX() {
		return _x;
	}

	public void setX(int x) {
		_x = x;
	}

	public int getY() {
		return _y;
	}

	public void setY(int y) {
		_y = y;
	}

	public void set(Point pt) {
		_x = pt._x;
		_y = pt._y;
	}

	public void set(int x, int y) {
		_x = x;
		_y = y;
	}

	private static final int HEADING_TABLE_X[] = { 0, 1, 1, 1, 0, -1, -1, -1 };
	private static final int HEADING_TABLE_Y[] = { -1, -1, 0, 1, 1, 1, 0, -1 };

	public static int headingDeltaX(int heading) {
		return HEADING_TABLE_X[heading];
	}

	public static int headingDeltaY(int heading) {
		return HEADING_TABLE_Y[heading];
	}

	public void forward(int heading) {
		_x += headingDeltaX(heading);
		_y += headingDeltaY(heading);
	}

	public void backward(int heading) {
		_x -= headingDeltaX(heading);
		_y -= headingDeltaY(heading);
	}

	public double getLineDistance(Point pt) {
		return getLineDistance(pt.getX(), pt.getY());
	}

	public double getLineDistance(int x, int y) {
		return lineDistance(getX(), getY(), x, y);
	}

	public static double lineDistance(int fromX, int fromY, int toX, int toY) {
		long dx = toX - fromX;
		long dy = toY - fromY;
		return Math.sqrt(dx * dx + dy * dy);
	}

	public int getTileLineDistance(Point pt) {
		return getTileLineDistance(pt.getX(), pt.getY());
	}

	public int getTileLineDistance(int x, int y) {
		return tileLineDistance(getX(), getY(), x, y);
	}

	public static int tileLineDistance(int fromX, int fromY, int toX, int toY) {
		return Math.max(Math.abs(toX - fromX), Math.abs(toY - fromY));
	}

	public int getTileDistance(Point pt) {
		return getTileDistance(pt.getX(), pt.getY());
	}

	public int getTileDistance(int x, int y) {
		return tileDistance(getX(), getY(), x, y);
	}

	public static int tileDistance(int fromX, int fromY, int toX, int toY) {
		return Math.abs(toX - fromX) + Math.abs(toY - fromY);
	}

	public boolean isInScreen(Point pt) {
		return isInScreen(getX(), getY(), pt.getX(), pt.getY());
	}

	public static boolean isInScreen(int fromX, int fromY, int toX, int toY) {
		int distance = tileDistance(fromX, fromY, toX, toY);
		if (distance > SCREEN_RADIUS) {
			return false;
		}
		if (distance <= 19) {
			return true;
		}
		int shiftedDistance = tileDistance(fromX - 20, fromY - 20, toX, toY);
		return 23 <= shiftedDistance && shiftedDistance <= 56;
	}

	public static int monsterSightRadius(int range) {
		return range < 0 ? SCREEN_RADIUS : Math.min(range, SCREEN_RADIUS);
	}

	public static boolean isInMonsterSight(int playerX, int playerY, int monsterX, int monsterY, int range) {
		if (range == -1) return isInScreen(playerX, playerY, monsterX, monsterY);
		final int dx = Math.abs(monsterX - playerX);
		final int dy = Math.abs(monsterY - playerY);
		return Math.max(dx, dy) <= range && dx + dy <= SCREEN_RADIUS;
	}

	public boolean isSamePoint(Point pt) {
		return (pt.getX() == getX() && pt.getY() == getY());
	}

	@Override
	public int hashCode() {
		return 7 * getX() + getY();
	}

	@Override
	public boolean equals(Object obj) {
		if (!(obj instanceof Point)) {
			return false;
		}
		Point pt = (Point) obj;
		return (this.getX() == pt.getX()) && (this.getY() == pt.getY());
	}

	@Override
	public String toString() {
		return String.format("(%d, %d)", _x, _y);
	}
}

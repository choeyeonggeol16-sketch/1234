package l1j.server.server.model.world.cleanup;

import l1j.server.server.model.CWorldObject;

public interface MapCleanerFilter {
	public boolean isFilter(CWorldObject obj);
}

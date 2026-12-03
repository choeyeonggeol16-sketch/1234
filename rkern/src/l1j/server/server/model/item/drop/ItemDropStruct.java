package l1j.server.server.model.item.drop;

/** NC ItemDropStruct adapted to L1's existing independent million-unit chance.
 * The owning NPC template supplies the class ID; each immutable row is shared. */
public record ItemDropStruct(int itemClassId, int dropMin, int dropMax, int dropProb) {}

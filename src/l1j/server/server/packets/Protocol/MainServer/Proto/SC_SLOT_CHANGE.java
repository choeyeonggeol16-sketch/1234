package l1j.server.server.packets.Protocol.MainServer.Proto;

import l1j.server.server.model.network.core.connection.CUserSocket;
import l1j.server.server.packets.Protocol.MainServer.Proto.Proto;
import java.util.List;

import l1j.server.server.model.Instance.User;
import l1j.server.server.packets.Protocol.MainServer.Proto.ProtoMsg;
import l1j.server.server.packets.Protocol.MainServer.Proto.ProtoPacket;
import l1j.server.server.packets.Protocol.MainServer.Proto.ProtoWriter;

public final class SC_SLOT_CHANGE extends ProtoPacket {

	public static final int SLOT_CHANGE = 32;
	private static final int[] NO_ITEMS = new int[0];

	private final int _slotNumber;
	private final int[] _slot0Items;
	private final int[] _slot1Items;
	private final boolean _pcMode;
	private final boolean _valid;

	public static SC_SLOT_CHANGE create(int type, User pc) {
		return new SC_SLOT_CHANGE(type, pc);
	}

	public static SC_SLOT_CHANGE create(int type, int slot) {
		return new SC_SLOT_CHANGE(type, slot);
	}

	private SC_SLOT_CHANGE(int type, User pc) {
		_pcMode = true;

		if (type != SLOT_CHANGE || pc == null) {
			_slotNumber = 0;
			_slot0Items = NO_ITEMS;
			_slot1Items = NO_ITEMS;
			_valid = false;
			return;
		}

		_slotNumber = pc.getSlotNumber();
		_slot0Items = snapshot(pc.getSlotItems(0));
		_slot1Items = snapshot(pc.getSlotItems(1));
		_valid = true;
	}

	private SC_SLOT_CHANGE(int type, int slot) {
		_slotNumber = slot;
		_slot0Items = NO_ITEMS;
		_slot1Items = NO_ITEMS;
		_pcMode = false;
		_valid = type == SLOT_CHANGE;
	}

	@Override
	public int msgId() {
		return ProtoMsg.SC_SLOT_CHANGE;
	}

	@Override
	protected void body(ProtoWriter w) {
		writeFields(w, _slotNumber, _slot0Items, _slot1Items, _pcMode, _valid);
	}

	private static int[] snapshot(List<Integer> items) {
		if (items == null || items.isEmpty())
			return NO_ITEMS;

		final int[] out = new int[items.size()];
		int n = 0;

		for (Integer itemId : items) {
			if (itemId != null) {
				out[n++] = itemId;
			}
		}

		if (n == 0) return NO_ITEMS;
		if (n == out.length) {
			return out;
		}
		final int[] trimmed = new int[n];
		System.arraycopy(out, 0, trimmed, 0, n);
		return trimmed;
	}


    /** Direct serialization with primitive presence bits; no message instance. */
    public static void writeFields(ProtoWriter w, int _slotNumber, int[] _slot0Items, int[] _slot1Items, boolean _pcMode, boolean _valid) {
        if (!_valid) return;

        w.int32(1, _slotNumber);

        if (!_pcMode) return;

        w.msg(2).int32(1, 0);
        for (int itemId : _slot0Items)
            w.int32(2, itemId);
        w.end();

        w.msg(2).int32(1, 1);
        for (int itemId : _slot1Items)
            w.int32(2, itemId);
        w.end();

        w.int32(3, 2)
         .int32(4, 1);
    }

    public static boolean sendFields(User recipient, int _slotNumber, int[] _slot0Items, int[] _slot1Items, boolean _pcMode, boolean _valid) {
        return sendFields(recipient == null ? null : recipient.getNetConnection(), _slotNumber, _slot0Items, _slot1Items, _pcMode, _valid);
    }

    public static boolean sendFields(CUserSocket recipient, int _slotNumber, int[] _slot0Items, int[] _slot1Items, boolean _pcMode, boolean _valid) {
        final ProtoWriter writer = Proto.begin(recipient, ProtoMsg.SC_SLOT_CHANGE, Proto.capacityBound(65535L));
        if (writer == null) return false;
        try {
            writeFields(writer, _slotNumber, _slot0Items, _slot1Items, _pcMode, _valid);
            return Proto.commit(writer);
        } finally {
            Proto.abort(writer);
        }
    }

    public static byte[] encodeFields(int _slotNumber, int[] _slot0Items, int[] _slot1Items, boolean _pcMode, boolean _valid) {
        final ProtoWriter writer = ProtoWriter.tl();
        writeFields(writer, _slotNumber, _slot0Items, _slot1Items, _pcMode, _valid);
        return writer.finishWithTrailer(ProtoMsg.SC_SLOT_CHANGE);
    }

    private static boolean sendCtor(CUserSocket recipient, int type, User pc) {
        if (type != SLOT_CHANGE || pc == null) return sendFields(recipient, 0, NO_ITEMS, NO_ITEMS, true, false);
        return sendFields(recipient, pc.getSlotNumber(), snapshot(pc.getSlotItems(0)),
                snapshot(pc.getSlotItems(1)), true, true);
    }

    private static boolean sendCtor(CUserSocket recipient, int type, int slot) {
        return sendFields(recipient, slot, NO_ITEMS, NO_ITEMS, false, type == SLOT_CHANGE);
    }

    public static boolean sendCreate(CUserSocket protoRecipient, int type, User pc) {
        return sendCtor(protoRecipient, type, pc);
    }

    public static boolean sendCreate(User protoRecipient, int type, User pc) {
        return sendCreate(protoRecipient == null ? null : protoRecipient.getNetConnection(), type, pc);
    }

    public static boolean sendCreate(CUserSocket protoRecipient, int type, int slot) {
        return sendCtor(protoRecipient, type, slot);
    }

    public static boolean sendCreate(User protoRecipient, int type, int slot) {
        return sendCreate(protoRecipient == null ? null : protoRecipient.getNetConnection(), type, slot);
    }
    public static boolean sendConstructed(CUserSocket protoRecipient, int type, User pc) { return sendCtor(protoRecipient, type, pc); }

    public static boolean sendConstructed(
            User protoRecipient, int type, User pc) { return sendCtor(protoRecipient == null ? null : protoRecipient.getNetConnection(), type, pc); }

    public static boolean sendConstructed(CUserSocket protoRecipient, int type, int slot) { return sendCtor(protoRecipient, type, slot); }

    public static boolean sendConstructed(
            User protoRecipient, int type, int slot) { return sendCtor(protoRecipient == null ? null : protoRecipient.getNetConnection(), type, slot); }

}

// 대화 채널에 맞춘 채팅 내용을 전송한다.
package l1j.server.server.model.network.core.sc.packet;

import java.nio.ByteBuffer;
import java.nio.charset.Charset;
import java.util.List;

import l1j.server.server.Opcodes;
import l1j.server.server.model.CWorld;
import l1j.server.server.model.Instance.User;
import l1j.server.server.model.network.buffer.Assemble;
import l1j.server.server.model.network.core.broadcast.CSharedBroadcast;
import l1j.server.server.model.network.core.connection.CIOBufferEx.CIOFrame;
import l1j.server.server.model.network.core.connection.CUserSocket;

public final class SC_ChatPacket {

    public static boolean sendDirect(User recipient, User source, String chat) {
        return sendDirectRaw(recipient, MODE_MSG_TYPE1, Opcodes.S_MESSAGE, 1, 0,
                chat == null ? "" : chat, "", 0, 0);
    }

    public static boolean sendDirect(User recipient, User source, String chat, int test) {
        return sendDirectRaw(recipient, MODE_SAY_TEST, Opcodes.S_SAY, 15,
                source == null ? 0 : source.getId(), chat == null ? "" : chat, "", 0, 0);
    }

    public static boolean sendDirect(User recipient, String chat) {
        return sendDirectRaw(recipient, MODE_MSG_GLOBAL, Opcodes.S_MESSAGE, 0x0F,
                0, chat == null ? "" : chat, "", 0, 0);
    }

    public static boolean sendDirect(User recipient, String chat, int opcode) {
        return sendDirectRaw(recipient, MODE_OPCODE_TYPE2, opcode, 2,
                0, chat == null ? "" : chat, "", 0, 0);
    }

    private static boolean fitsBroadcastChat(String text, boolean includeObjectId) {
        final long fixed=5L+(includeObjectId?4L:0L);
        if(fixed+2L*text.length()<=0xFFFFL)return true;
        return fixed+text.getBytes(Charset.forName("MS949")).length<=0xFFFFL;
    }

    public static void broadcastMessage(String chat) {
        final String safe=chat==null?"":chat;
        if(!fitsBroadcastChat(safe,false))return;
        CSharedBroadcast.sendWrittenAll(
                b -> writeNativeChat(b,Opcodes.S_MESSAGE,1,0,safe,false));
    }

    public static void broadcastOpcode(String chat, int opcode) {
        final String safe=chat==null?"":chat;
        if(!fitsBroadcastChat(safe,false))return;
        CSharedBroadcast.sendWrittenAll(
                b -> writeNativeChat(b,opcode,2,0,safe,false));
    }

    public static boolean sendComplex0(User receiver, User source, String chat, int opcode) {
        if (source == null) return false;
        final String name = source.getName() == null ? "" : source.getName();
        return sendDirectRaw(receiver, MODE_COMPLEX_0, opcode, 0, source.getId(),
                name + ": " + (chat == null ? "" : chat), "", 0, 0);
    }

    public static void broadcastComplex0(User source, String chat, int opcode) {
        if(source==null)return;
        final String name=source.getName()==null?"":source.getName();
        final String formatted=name+": "+(chat==null?"":chat);
        if(!fitsBroadcastChat(formatted,true))return;
        final CWorld world=CWorld.getInstance();
        final List<User> visible=world.borrowVisiblePlayerFast(source);
        try {
            CSharedBroadcast.sendWrittenRecipientsBestEffort(visible,
                b -> writeNativeChat(b,opcode,0,source.getId(),formatted,true));
        } finally {
            world.releaseVisiblePlayerFast(visible);
        }
    }

    private static void writeNativeChat(ByteBuffer b,int opcode,
            int type,int objectId,String text,boolean includeObjectId) {
        b.put((byte)opcode).put((byte)type);
        if(includeObjectId)b.putInt(objectId);
        CSharedBroadcast.writeMS949(b,text);
        b.put((byte)0);
    }

    public static CSharedBroadcast.NativeWireWriter nativeWriter(int opcode,int type,int objectId,String text,boolean includeObjectId) {
        final String value=text==null?"":text;
        if(!fitsBroadcastChat(value,includeObjectId))return null;
        return b -> writeNativeChat(b,opcode,type,objectId,value,includeObjectId);
    }
    public static CSharedBroadcast.NativeWireWriter nativeTargetWriter(String targetName,int type,String chat) {
        final String value=(targetName==null?"":targetName)+": "+(chat==null?"":chat);
        if(!fitsBroadcastChat(value,false))return null;
        return nativeWriter(Opcodes.S_MESSAGE,type,0,value,false);
    }

    private static boolean sendDirectRaw(User recipient, int mode, int opcode,
            int type, int objectId, String text1, String text2, int x, int y) {
        if (recipient == null || mode == 0) return false;
        final CUserSocket socket = recipient.getNetConnection();
        if (socket == null || !socket.isConnected()) return false;
        final CUserSocket c = socket;
        if (c == null || !c.isClientConnected()) return false;
        final long capacity = 32L + 4L * ((long) text1.length() + text2.length());
        if (capacity > Integer.MAX_VALUE) return false;
        final CIOFrame frame = c.beginDirectFrame((int) capacity);
        if (frame == null) return false;
        boolean committed = false;
        try {
            final Assemble buffer = frame.buffer();
            writePayload(buffer, mode, opcode, type, objectId, text1, text2, x, y);
            committed = c.commitDirectFrame(frame);
            return committed;
        } finally {
            if (!committed) c.abortDirectFrame(frame);
        }
    }

	private static final int MODE_TARGET_MSG   = 1;
	private static final int MODE_TELL         = 2;
	private static final int MODE_MSG_TYPE1    = 3;
	private static final int MODE_MSG_GLOBAL   = 4;
	private static final int MODE_SAY_TEST     = 5;
	private static final int MODE_OPCODE_TYPE2 = 6;

	private static final int MODE_COMPLEX_0     = 10;
	private static final int MODE_COMPLEX_2     = 12;
	private static final int MODE_COMPLEX_SIMPLE = 13;
	private static final int MODE_COMPLEX_14    = 14;
	private static final int MODE_COMPLEX_16    = 16;

    private SC_ChatPacket() {}

    public static boolean sendTargetMsg(User receiver, String targetName, int type, String chat) {
        final String formatted = "[" + (targetName == null ? "" : targetName) + "] " + (chat == null ? "" : chat);
        return sendDirectRaw(receiver, MODE_TARGET_MSG, Opcodes.S_MESSAGE, type, 0, formatted, "", 0, 0);
    }

	private static void writePayload(Assemble buffer, int mode, int opcode, int type, int objectId, String text1, String text2, int x, int y) {
		if (mode == 0) {
			return;
		}

		switch (mode) {
		case MODE_TARGET_MSG:
			buffer.writeC(opcode);
			buffer.writeC(type);
			buffer.writeS(text1);
			break;

		case MODE_TELL:
			buffer.writeC(opcode);
			buffer.writeS(text1);
			buffer.writeS(text2);
			break;

		case MODE_MSG_TYPE1:
			buffer.writeC(opcode);
			buffer.writeC(type);
			buffer.writeS(text1);
			break;

		case MODE_MSG_GLOBAL:
			buffer.writeC(opcode);
			buffer.writeC(type);
			buffer.writeD(objectId);
			buffer.writeS(text1);
			break;

		case MODE_SAY_TEST:
			buffer.writeC(opcode);
			buffer.writeC(type);
			buffer.writeD(objectId);
			buffer.writeS(text1);
			break;

		case MODE_OPCODE_TYPE2:
			buffer.writeC(opcode);
			buffer.writeC(type);
			buffer.writeS(text1);
			break;

		case MODE_COMPLEX_0:
			buffer.writeC(opcode);
			buffer.writeC(type);
			buffer.writeD(objectId);
			buffer.writeS(text1);
			break;

		case MODE_COMPLEX_2:
			buffer.writeC(opcode);
			buffer.writeC(type);
			buffer.writeD(objectId);
			buffer.writeS(text1);
			buffer.writeH(x);
			buffer.writeH(y);
			break;

		case MODE_COMPLEX_SIMPLE:
			buffer.writeC(opcode);
			buffer.writeC(type);
			buffer.writeS(text1);
			break;

		case MODE_COMPLEX_14:
			buffer.writeC(opcode);
			buffer.writeC(type);
			buffer.writeD(objectId);
			buffer.writeS(text1);
			break;

		case MODE_COMPLEX_16:
			buffer.writeC(opcode);
			buffer.writeS(text1);
			buffer.writeS(text2);
			break;

		default:
			break;
		}
	}

}

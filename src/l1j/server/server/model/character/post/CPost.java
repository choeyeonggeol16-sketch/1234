package l1j.server.server.model.character.post;

/** The existing L1 mail row, prepared before the CacheD receipt starts. */
public record CPost(int id, int code, long sentAtMillis, String sender, String receiver, int receiverId,
                    int type, String subject, String content) {
    public CPost {
        if (id <= 0 || receiverId <= 0 || sender == null || receiver == null || receiver.isEmpty()
                || type < 0 || type > 2 || subject == null || content == null)
            throw new IllegalArgumentException("Invalid mail");
    }

    public record Header(int id, int isCheck, int time, String sender, String subject) {
        public Header {
            if (sender == null) sender = "";
            if (subject == null) subject = "";
        }
    }
}

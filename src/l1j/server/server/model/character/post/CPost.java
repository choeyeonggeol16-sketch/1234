// 우편 한 통의 제목과 본문 등 편지 정보를 보관한다.
package l1j.server.server.model.character.post;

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

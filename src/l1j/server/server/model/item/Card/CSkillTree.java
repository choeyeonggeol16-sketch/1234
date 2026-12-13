// 수호성별 스킬 트리와 성장 정보를 화면에 표시한다.
package l1j.server.server.model.item.Card;

import java.util.ArrayList;
import java.util.List;

import l1j.server.server.Account;
import l1j.server.server.model.Instance.User;
import l1j.server.server.model.network.core.sc.packet.SC_NPCTalkReturn;

public class CSkillTree {

	public static void Info(User pc) {
		if (invalid(pc)) return;
		Account acc = pc.getAccount();
		List<String> args = prepareBaseArgs(acc);

		args.add(acc.getTree_iceq() != 0 ? "211" : "210");
		args.add(acc.getTree_fireq() != 0 ? "213" : "212");
		args.add(acc.getTree_final() != 0 ? "215" : "214");
		args.add(acc.getTree_ices() != 0 ? "217" : "216");
		args.add(acc.getTree_rain() != 0 ? "219" : "218");

		int sel = acc.getTree_select();
		args.add(sel == 569 ? "209" : "208");
		args.add(sel == 580 ? "209" : "208");
		args.add(sel == 600 ? "209" : "208");
		args.add(sel == 589 ? "209" : "208");
		args.add(sel == 562 ? "209" : "208");

		args.add(getAtunHeaderImg(acc.getTree_select4()));

		SC_NPCTalkReturn.sendList(pc, pc.getId(), "neitreese01", args);
	}

	public static void Info2(User pc) {
		if (invalid(pc)) return;
		Account acc = pc.getAccount();
		List<String> args = prepareBaseArgs(acc);

		args.add(acc.getTree_crim1() != 0 ? "242" : "241");
		args.add(acc.getTree_crim2() != 0 ? "244" : "243");
		args.add(acc.getTree_cri() != 0 ? "221" : "220");

		int sel = acc.getTree_select2();
		args.add(sel == 379 ? "209" : "208");
		args.add(sel == 394 ? "209" : "208");
		args.add(sel == 605 ? "209" : "208");

		args.add(getAtunHeaderImg(acc.getTree_select4()));

		SC_NPCTalkReturn.sendList(pc, pc.getId(), "neitreese02", args);
	}

	public static void Info3(User pc) {
		if (invalid(pc)) return;
		Account acc = pc.getAccount();
		List<String> args = prepareBaseArgs(acc);

		args.add(acc.getTree_ecil1() != 0 ? "236" : "235");
		args.add(acc.getTree_ecil2() != 0 ? "238" : "237");
		args.add(acc.getTree_ecil3() != 0 ? "240" : "239");

		int sel = acc.getTree_select3();
		args.add(sel == 420 ? "209" : "208");
		args.add(sel == 422 ? "209" : "208");
		args.add(sel == 426 ? "209" : "208");

		args.add(getAtunHeaderImg(acc.getTree_select4()));

		SC_NPCTalkReturn.sendList(pc, pc.getId(), "neitreese03", args);
	}

	public static void Info5(User pc) {
		if (invalid(pc)) return;
		Account acc = pc.getAccount();
		List<String> args = prepareBaseArgs(acc);

		args.add(acc.getTree_atun1() != 0 ? "249" : "248");
		args.add(acc.getTree_atun2() != 0 ? "251" : "250");
		args.add(acc.getTree_atun3() != 0 ? "253" : "252");

		int sel = acc.getTree_select4();
		args.add(sel == 20796 ? "209" : "208");
		args.add(sel == 19052 ? "209" : "208");
		args.add(sel == 19055 ? "209" : "208");

		args.add(getAtunHeaderImg(sel));

		SC_NPCTalkReturn.sendList(pc, pc.getId(), "inshop01", args);
	}

	public static void Info4(User pc) {
		if (invalid(pc)) return;
		Account acc = pc.getAccount();

		HeaderInfo h1 = getJowHeader(acc.getTree_select());
		HeaderInfo h2 = getKristerHeader(acc.getTree_select2());
		HeaderInfo h3 = getIsilotteHeader(acc.getTree_select3());
		String h4 = getAtunHeaderImg(acc.getTree_select4());

		String[] args = {
				h1.img, h2.img, h3.img, h4, h1.name, h2.name, h3.name
		};

		SC_NPCTalkReturn.send(pc, pc.getId(), "neitree", args);
	}

	private static List<String> prepareBaseArgs(Account acc) {
		List<String> args = new ArrayList<>();
		HeaderInfo h1 = getJowHeader(acc.getTree_select());
		HeaderInfo h2 = getKristerHeader(acc.getTree_select2());
		HeaderInfo h3 = getIsilotteHeader(acc.getTree_select3());

		args.add(h1.img);
		args.add(h2.img);
		args.add(h3.img);
		args.add(h1.name);
		args.add(h2.name);
		args.add(h3.name);
		return args;
	}

	private static HeaderInfo getJowHeader(int sel) {
		switch (sel) {
		case 569: return new HeaderInfo("224", "[조우 활성화 : 아이스 퀘이크]");
		case 580: return new HeaderInfo("225", "[조우 활성화 : 파이어 퀘이크]");
		case 600: return new HeaderInfo("226", "[조우 활성화 : 파이널 붐]");
		case 589: return new HeaderInfo("227", "[조우 활성화 : 아이스 스트라이크]");
		case 562: return new HeaderInfo("228", "[조우 활성화 : 크리티컬 레인보우]");
		default:  return new HeaderInfo("222", "[조우 활성화 : 없음]");
		}
	}

	private static HeaderInfo getKristerHeader(int sel) {
		switch (sel) {
		case 379: return new HeaderInfo("233", "[크리스터 활성화 : 크리티컬 샷]");
		case 394: return new HeaderInfo("234", "[크리스터 활성화 : 크리티컬 차지]");
		case 605: return new HeaderInfo("229", "[크리스터 활성화 : 크리티컬 쇼크]");
		default:  return new HeaderInfo("222", "[크리스터 활성화 : 없음]");
		}
	}

	private static HeaderInfo getIsilotteHeader(int sel) {
		switch (sel) {
		case 420: return new HeaderInfo("230", "[이실로테 활성화 : 스완 붐]");
		case 422: return new HeaderInfo("231", "[이실로테 활성화 : 스완 웨이브]");
		case 426: return new HeaderInfo("232", "[이실로테 활성화 : 스완 라이징]");
		default:  return new HeaderInfo("222", "[이실로테 활성화 : 없음]");
		}
	}

	private static String getAtunHeaderImg(int sel) {
		switch (sel) {
		case 20796: return "245";
		case 19052: return "246";
		case 19055: return "247";
		default:    return "222";
		}
	}

	private static boolean invalid(User pc) {
		return pc == null || pc.isDead() || pc.getAccount() == null;
	}

	private static class HeaderInfo {
		String img, name;
		HeaderInfo(String img, String name) { this.img = img; this.name = name; }
	}
}

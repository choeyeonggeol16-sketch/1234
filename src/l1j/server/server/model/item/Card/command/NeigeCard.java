package l1j.server.server.model.item.Card.command;

import l1j.server.server.model.Instance.L1PcInstance;
import l1j.server.server.model.item.Card.L1CardA;
import l1j.server.server.model.item.Card.L1CardC;
import l1j.server.server.model.item.Card.L1CardAlchemy2;
import l1j.server.server.model.item.Card.L1CardHPast;
import l1j.server.server.model.item.Card.L1CardHeroList;
import l1j.server.server.model.item.Card.L1CardStep2;
import l1j.server.server.model.network.core.sc.packet.SC_ChatPacket;
import l1j.server.server.model.network.core.sc.packet.SC_NPCTalkReturn;
import l1j.server.server.model.network.core.sc.packet.SC_SkillSound;

public class NeigeCard{

	boolean spawnTF = false;  


	private static NeigeCard _instance; 
	
	private NeigeCard() {
	}

	public static NeigeCard getInstance() {
		if (_instance == null) {
			_instance = new NeigeCard(); 
		}
		return _instance;
	}
	


public static boolean Neige(L1PcInstance pc, String s) {

		String s2 = s;
		// Pending CacheD card receipts own the selection until their CIO completion.
		// Do not let UI changes overwrite a committed synthesis selection.
		if (pc.isItemTransferBusy() && s2 != null
		        && (s2.equals("rnlpolyfir")
                || s2.equals("rnlpolyph")
                || s2.startsWith("rnlpolych")
                || s2.equals("rnlpolysh")
                || s2.startsWith("rnalce"))) return true;
		switch (s2) {
		case "rnlpolyshm00":
			SC_NPCTalkReturn.send(pc, pc.getId(), "2008bonus1");
			return true;
		case "rnlpolyshm01":
			L1CardHeroList.cardlistA(pc);
			return true;
		case "rnlpolyshm02":
			L1CardHeroList.cardlistB(pc);
			return true;
		case "rnlpolyshm03":
			L1CardHeroList.cardlistC(pc);
			return true;
		//영웅*********************************************************************************************
			//만능 3가지
		case "rnlpolyh01":
			if(pc.getAccount().getInfo_heaven_poly() != 0){
				if (!(pc.getInventory().HaveItemByClassId(875640379, 1))) {
					SC_ChatPacket.sendDirect(pc, pc, "\\aG변신주문서가 부족합니다.");
					return false;
				}
				if(pc.isInvisble()){
					pc.sendPackets("지금은 사용할 수 없는 상태입니다.");
					return false;
				}

			NeigeMorph.applyPaid(pc, 20528);
			}
			return false;
		case "rnlpolyh02":
			if(pc.getAccount().gethero01() != 0){
				if (!(pc.getInventory().HaveItemByClassId(875640379, 1))) {
					SC_ChatPacket.sendDirect(pc, pc, "\\aG변신주문서가 부족합니다.");
					return false;
				}
				if(pc.isInvisble()){
					pc.sendPackets("지금은 사용할 수 없는 상태입니다.");
					return false;
				}

			NeigeMorph.applyPaid(pc, 21226);
			}
			return false;
		case "rnlpolyh03":

			if(pc.getAccount().gethero02() != 0){
				if (!(pc.getInventory().HaveItemByClassId(875640379, 1))) {
					SC_ChatPacket.sendDirect(pc, pc, "\\aG변신주문서가 부족합니다.");
					return false;
				}
				if(pc.isInvisble()){
					pc.sendPackets("지금은 사용할 수 없는 상태입니다.");
					return false;
				}

			NeigeMorph.applyPaid(pc, 21233);
			}
			return false;
			//근거리
		case "rnlpolyh04":
			if(pc.getAccount().gethero03() != 0){
				if (!(pc.getInventory().HaveItemByClassId(875640379, 1))) {
					SC_ChatPacket.sendDirect(pc, pc, "\\aG변신주문서가 부족합니다.");
					return false;
				}
				if(pc.isInvisble()){
					pc.sendPackets("지금은 사용할 수 없는 상태입니다.");
					return false;
				}

			NeigeMorph.applyPaid(pc, 21184);
			}
			return false;
		case "rnlpolyh05":
			if(pc.getAccount().gethero04() != 0){
				if (!(pc.getInventory().HaveItemByClassId(875640379, 1))) {
					SC_ChatPacket.sendDirect(pc, pc, "\\aG변신주문서가 부족합니다.");
					return false;
				}
				if(pc.isInvisble()){
					pc.sendPackets("지금은 사용할 수 없는 상태입니다.");
					return false;
				}

			NeigeMorph.applyPaid(pc, 21187);
			}
			return false;
		case "rnlpolyh06":
			if(pc.getAccount().gethero05() != 0){
				if (!(pc.getInventory().HaveItemByClassId(875640379, 1))) {
					SC_ChatPacket.sendDirect(pc, pc, "\\aG변신주문서가 부족합니다.");
					return false;
				}
				if(pc.isInvisble()){
					pc.sendPackets("지금은 사용할 수 없는 상태입니다.");
					return false;
				}

			NeigeMorph.applyPaid(pc, 21218);
			}
			return false;
		case "rnlpolyh07":
			if(pc.getAccount().gethero06() != 0){
				if (!(pc.getInventory().HaveItemByClassId(875640379, 1))) {
					SC_ChatPacket.sendDirect(pc, pc, "\\aG변신주문서가 부족합니다.");
					return false;
				}
				if(pc.isInvisble()){
					pc.sendPackets("지금은 사용할 수 없는 상태입니다.");
					return false;
				}

			NeigeMorph.applyPaid(pc, 21180);
			}
			return false;
		case "rnlpolyh08":
			if(pc.getAccount().gethero07() != 0){
				if (!(pc.getInventory().HaveItemByClassId(875640379, 1))) {
					SC_ChatPacket.sendDirect(pc, pc, "\\aG변신주문서가 부족합니다.");
					return false;
				}
				if(pc.isInvisble()){
					pc.sendPackets("지금은 사용할 수 없는 상태입니다.");
					return false;
				}

			NeigeMorph.applyPaid(pc, 21194);
			}
			return false;
		case "rnlpolyh09":
			if(pc.getAccount().getInfo_assm_poly() != 0){
				if (!(pc.getInventory().HaveItemByClassId(875640379, 1))) {
					SC_ChatPacket.sendDirect(pc, pc, "\\aG변신주문서가 부족합니다.");
					return false;
				}
				if(pc.isInvisble()){
					pc.sendPackets("지금은 사용할 수 없는 상태입니다.");
					return false;
				}

			NeigeMorph.applyPaid(pc, 18347);
			}
			return false;
		case "rnlpolyh10":
			if(pc.getAccount().gethero08() != 0){
				if (!(pc.getInventory().HaveItemByClassId(875640379, 1))) {
					SC_ChatPacket.sendDirect(pc, pc, "\\aG변신주문서가 부족합니다.");
					return false;
				}
				if(pc.isInvisble()){
					pc.sendPackets("지금은 사용할 수 없는 상태입니다.");
					return false;
				}

			NeigeMorph.applyPaid(pc, 21198);
			}
			return false;
		case "rnlpolyh11":
			if(pc.getAccount().gethero09() != 0){
				if (!(pc.getInventory().HaveItemByClassId(875640379, 1))) {
					SC_ChatPacket.sendDirect(pc, pc, "\\aG변신주문서가 부족합니다.");
					return false;
				}
				if(pc.isInvisble()){
					pc.sendPackets("지금은 사용할 수 없는 상태입니다.");
					return false;
				}

			NeigeMorph.applyPaid(pc, 21202);
			}
			return false;
		case "rnlpolyh12":
			if(pc.getAccount().getInfo_unik_poly() != 0){
				if (!(pc.getInventory().HaveItemByClassId(875640379, 1))) {
					SC_ChatPacket.sendDirect(pc, pc, "\\aG변신주문서가 부족합니다.");
					return false;
				}
				if(pc.isInvisble()){
					pc.sendPackets("지금은 사용할 수 없는 상태입니다.");
					return false;
				}

			NeigeMorph.applyPaid(pc, 18375);
			}
			return false;
		case "rnlpolyh13":
			if(pc.getAccount().gethero10() != 0){
				if (!(pc.getInventory().HaveItemByClassId(875640379, 1))) {
					SC_ChatPacket.sendDirect(pc, pc, "\\aG변신주문서가 부족합니다.");
					return false;
				}
				if(pc.isInvisble()){
					pc.sendPackets("지금은 사용할 수 없는 상태입니다.");
					return false;
				}

			NeigeMorph.applyPaid(pc, 21237);
			}
			return false;
		case "rnlpolyh14":
			if(pc.getAccount().gethero11() != 0){
				if (!(pc.getInventory().HaveItemByClassId(875640379, 1))) {
					SC_ChatPacket.sendDirect(pc, pc, "\\aG변신주문서가 부족합니다.");
					return false;
				}
				if(pc.isInvisble()){
					pc.sendPackets("지금은 사용할 수 없는 상태입니다.");
					return false;
				}

			NeigeMorph.applyPaid(pc, 21241);
			}
			return false;
		case "rnlpolyh15":
			if(pc.getAccount().getInfo_val_poly() != 0){
				if (!(pc.getInventory().HaveItemByClassId(875640379, 1))) {
					SC_ChatPacket.sendDirect(pc, pc, "\\aG변신주문서가 부족합니다.");
					return false;
				}
				if(pc.isInvisble()){
					pc.sendPackets("지금은 사용할 수 없는 상태입니다.");
					return false;
				}

			NeigeMorph.applyPaid(pc, 18320);
			}
			return false;
		case "rnlpolyh16":
			if(pc.getAccount().getInfo_larry_poly() != 0){
				if (!(pc.getInventory().HaveItemByClassId(875640379, 1))) {
					SC_ChatPacket.sendDirect(pc, pc, "\\aG변신주문서가 부족합니다.");
					return false;
				}
				if(pc.isInvisble()){
					pc.sendPackets("지금은 사용할 수 없는 상태입니다.");
					return false;
				}

			NeigeMorph.applyPaid(pc, 18323);
			}
			return false;
		case "rnlpolyh17":
			if(pc.getAccount().getInfo_gunter_poly() != 0){
				if (!(pc.getInventory().HaveItemByClassId(875640379, 1))) {
					SC_ChatPacket.sendDirect(pc, pc, "\\aG변신주문서가 부족합니다.");
					return false;
				}
				if(pc.isInvisble()){
					pc.sendPackets("지금은 사용할 수 없는 상태입니다.");
					return false;
				}

			NeigeMorph.applyPaid(pc, 18326);
			}
			return false;
		case "rnlpolyh18":
			if(pc.getAccount().getInfo_depor_poly() != 0){
				if (!(pc.getInventory().HaveItemByClassId(875640379, 1))) {
					SC_ChatPacket.sendDirect(pc, pc, "\\aG변신주문서가 부족합니다.");
					return false;
				}
				if(pc.isInvisble()){
					pc.sendPackets("지금은 사용할 수 없는 상태입니다.");
					return false;
				}

			NeigeMorph.applyPaid(pc, 18329);
			}
			return false;
		case "rnlpolyh19":
			if(pc.getAccount().getInfo_deathred_poly() != 0){
				if (!(pc.getInventory().HaveItemByClassId(875640379, 1))) {
					SC_ChatPacket.sendDirect(pc, pc, "\\aG변신주문서가 부족합니다.");
					return false;
				}
				if(pc.isInvisble()){
					pc.sendPackets("지금은 사용할 수 없는 상태입니다.");
					return false;
				}

			NeigeMorph.applyPaid(pc, 18340);
			}
			return false;
		case "rnlpolyh20":
			if(pc.getAccount().getInfo_ecil_poly() != 0){
				if (!(pc.getInventory().HaveItemByClassId(875640379, 1))) {
					SC_ChatPacket.sendDirect(pc, pc, "\\aG변신주문서가 부족합니다.");
					return false;
				}
				if(pc.isInvisble()){
					pc.sendPackets("지금은 사용할 수 없는 상태입니다.");
					return false;
				}

			NeigeMorph.applyPaid(pc, 18344);
			}
			return false;
		case "rnlpolyh21":
			if(pc.getAccount().gethero12() != 0){
				if (!(pc.getInventory().HaveItemByClassId(875640379, 1))) {
					SC_ChatPacket.sendDirect(pc, pc, "\\aG변신주문서가 부족합니다.");
					return false;
				}
				if(pc.isInvisble()){
					pc.sendPackets("지금은 사용할 수 없는 상태입니다.");
					return false;
				}

			NeigeMorph.applyPaid(pc, 21249);
			}
			return false;
			//원거리
		case "rnlpolyh22":
			if(pc.getAccount().gethero13() != 0){
				if (!(pc.getInventory().HaveItemByClassId(875640379, 1))) {
					SC_ChatPacket.sendDirect(pc, pc, "\\aG변신주문서가 부족합니다.");
					return false;
				}
				if(pc.isInvisble()){
					pc.sendPackets("지금은 사용할 수 없는 상태입니다.");
					return false;
				}

			NeigeMorph.applyPaid(pc, 21189);
			}
			return false;
		case "rnlpolyh23":
			if(pc.getAccount().gethero14() != 0){
				if (!(pc.getInventory().HaveItemByClassId(875640379, 1))) {
					SC_ChatPacket.sendDirect(pc, pc, "\\aG변신주문서가 부족합니다.");
					return false;
				}
				if(pc.isInvisble()){
					pc.sendPackets("지금은 사용할 수 없는 상태입니다.");
					return false;
				}

			NeigeMorph.applyPaid(pc, 21192);
			}
			return false;
		case "rnlpolyh24":
			if(pc.getAccount().gethero15() != 0){
				if (!(pc.getInventory().HaveItemByClassId(875640379, 1))) {
					SC_ChatPacket.sendDirect(pc, pc, "\\aG변신주문서가 부족합니다.");
					return false;
				}
				if(pc.isInvisble()){
					pc.sendPackets("지금은 사용할 수 없는 상태입니다.");
					return false;
				}

			NeigeMorph.applyPaid(pc, 21209);
			}
			return false;
		case "rnlpolyh25":
			if(pc.getAccount().gethero16() != 0){
				if (!(pc.getInventory().HaveItemByClassId(875640379, 1))) {
					SC_ChatPacket.sendDirect(pc, pc, "\\aG변신주문서가 부족합니다.");
					return false;
				}
				if(pc.isInvisble()){
					pc.sendPackets("지금은 사용할 수 없는 상태입니다.");
					return false;
				}

			NeigeMorph.applyPaid(pc, 21222);
			}
			return false;
		case "rnlpolyh26":
			if(pc.getAccount().getInfo_unir_poly() != 0){
				if (!(pc.getInventory().HaveItemByClassId(875640379, 1))) {
					SC_ChatPacket.sendDirect(pc, pc, "\\aG변신주문서가 부족합니다.");
					return false;
				}
				if(pc.isInvisble()){
					pc.sendPackets("지금은 사용할 수 없는 상태입니다.");
					return false;
				}

			NeigeMorph.applyPaid(pc, 18388);
			}
			return false;
		case "rnlpolyh27":
			if(pc.getAccount().getInfo_yozil_poly() != 0){
				if (!(pc.getInventory().HaveItemByClassId(875640379, 1))) {
					SC_ChatPacket.sendDirect(pc, pc, "\\aG변신주문서가 부족합니다.");
					return false;
				}
				if(pc.isInvisble()){
					pc.sendPackets("지금은 사용할 수 없는 상태입니다.");
					return false;
				}

			NeigeMorph.applyPaid(pc, 18391);
			}
			return false;
		case "rnlpolyh28":
			if(pc.getAccount().getInfo_owen_poly() != 0){
				if (!(pc.getInventory().HaveItemByClassId(875640379, 1))) {
					SC_ChatPacket.sendDirect(pc, pc, "\\aG변신주문서가 부족합니다.");
					return false;
				}
				if(pc.isInvisble()){
					pc.sendPackets("지금은 사용할 수 없는 상태입니다.");
					return false;
				}

			NeigeMorph.applyPaid(pc, 18394);
			}
			return false;
		case "rnlpolyh29":
			if(pc.getAccount().getInfo_helv_poly() != 0){
				if (!(pc.getInventory().HaveItemByClassId(875640379, 1))) {
					SC_ChatPacket.sendDirect(pc, pc, "\\aG변신주문서가 부족합니다.");
					return false;
				}
				if(pc.isInvisble()){
					pc.sendPackets("지금은 사용할 수 없는 상태입니다.");
					return false;
				}

			NeigeMorph.applyPaid(pc, 18398);
			}
			return false;
			//마법
		case "rnlpolyh30":
			if(pc.getAccount().gethero17() != 0){
				if (!(pc.getInventory().HaveItemByClassId(875640379, 1))) {
					SC_ChatPacket.sendDirect(pc, pc, "\\aG변신주문서가 부족합니다.");
					return false;
				}
				if(pc.isInvisble()){
					pc.sendPackets("지금은 사용할 수 없는 상태입니다.");
					return false;
				}

			NeigeMorph.applyPaid(pc, 21205);
			}
			return false;
		case "rnlpolyh31":
			if(pc.getAccount().gethero18() != 0){
				if (!(pc.getInventory().HaveItemByClassId(875640379, 1))) {
					SC_ChatPacket.sendDirect(pc, pc, "\\aG변신주문서가 부족합니다.");
					return false;
				}
				if(pc.isInvisble()){
					pc.sendPackets("지금은 사용할 수 없는 상태입니다.");
					return false;
				}

			NeigeMorph.applyPaid(pc, 21213);
			}
			return false;
		case "rnlpolyh32":
			if(pc.getAccount().gethero19() != 0){
				if (!(pc.getInventory().HaveItemByClassId(875640379, 1))) {
					SC_ChatPacket.sendDirect(pc, pc, "\\aG변신주문서가 부족합니다.");
					return false;
				}
				if(pc.isInvisble()){
					pc.sendPackets("지금은 사용할 수 없는 상태입니다.");
					return false;
				}

			NeigeMorph.applyPaid(pc, 21229);
			}
			return false;
		case "rnlpolyh33":
			if(pc.getAccount().gethero20() != 0){
				if (!(pc.getInventory().HaveItemByClassId(875640379, 1))) {
					SC_ChatPacket.sendDirect(pc, pc, "\\aG변신주문서가 부족합니다.");
					return false;
				}
				if(pc.isInvisble()){
					pc.sendPackets("지금은 사용할 수 없는 상태입니다.");
					return false;
				}

			NeigeMorph.applyPaid(pc, 21245);
			}
			return false;
		case "rnlpolyh34":
			if(pc.getAccount().getInfo_unim_poly() != 0){
				if (!(pc.getInventory().HaveItemByClassId(875640379, 1))) {
					SC_ChatPacket.sendDirect(pc, pc, "\\aG변신주문서가 부족합니다.");
					return false;
				}
				if(pc.isInvisble()){
					pc.sendPackets("지금은 사용할 수 없는 상태입니다.");
					return false;
				}

			NeigeMorph.applyPaid(pc, 18379);
			}
			return false;
		case "rnlpolyh35":
			if(pc.getAccount().getInfo_kerep_poly() != 0){
				if (!(pc.getInventory().HaveItemByClassId(875640379, 1))) {
					SC_ChatPacket.sendDirect(pc, pc, "\\aG변신주문서가 부족합니다.");
					return false;
				}
				if(pc.isInvisble()){
					pc.sendPackets("지금은 사용할 수 없는 상태입니다.");
					return false;
				}

			NeigeMorph.applyPaid(pc, 18368);
			}
			return false;
		case "rnlpolyh36":
			if(pc.getAccount().getInfo_jowo_poly() != 0){
				if (!(pc.getInventory().HaveItemByClassId(875640379, 1))) {
					SC_ChatPacket.sendDirect(pc, pc, "\\aG변신주문서가 부족합니다.");
					return false;
				}
				if(pc.isInvisble()){
					pc.sendPackets("지금은 사용할 수 없는 상태입니다.");
					return false;
				}

			NeigeMorph.applyPaid(pc, 18372);
			}
			return false;
			//첫 선택************************************************************************************
		case "rnlpolyfir":
			pc.getAccount().setInfo_card_a(0);
			pc.getAccount().setInfo_card_b(0);
			pc.getAccount().setInfo_card_c(0);
			pc.getAccount().setInfo_card_d(0);
			SC_SkillSound.send(pc, pc.getId(), 21174);
			L1CardStep2.LegendAlchemyF(pc);
			return true;
			//랜덤 선택***********************************************************************************
		case "rnlpolyph":
			L1CardHPast.L1PastSelct(pc);
			return true;
			//카드 취소***********************************************************************************
		case "rnlpolych1":
			pc.getAccount().setInfo_card_a(0);
			L1CardA.cardlist(pc);
			return true;
		case "rnlpolych2":
			pc.getAccount().setInfo_card_b(0);
			L1CardA.cardlist(pc);
			return true;
		case "rnlpolych3":
			pc.getAccount().setInfo_card_c(0);
			L1CardA.cardlist(pc);
			return true;
		case "rnlpolych4":
			pc.getAccount().setInfo_card_d(0);
			L1CardA.cardlist(pc);
			return true;
			//합성하기 클릭 ********************************************************************************
		case "rnlpolysh":
			SC_SkillSound.send(pc, pc.getId(), 21174);
			L1CardAlchemy2.HeroAlchemy1(pc);
			return true;
			//*******************합성 시도 ****************************************************************************************************
		case "rnalce01":
			return selectSynthesisCard(pc, 1, pc.getAccount().getInfo_heaven_poly() > 1, false);
		case "rnalce02":
			return selectSynthesisCard(pc, 2, pc.getAccount().gethero01() > 1, false);
		case "rnalce03":
			return selectSynthesisCard(pc, 3, pc.getAccount().gethero02() > 1, false);
		case "rnalce04":
			return selectSynthesisCard(pc, 4, pc.getAccount().gethero03() > 1, false);
		case "rnalce05":
			return selectSynthesisCard(pc, 5, pc.getAccount().gethero04() > 1, false);
		case "rnalce06":
			return selectSynthesisCard(pc, 6, pc.getAccount().gethero13() > 1, false);
		case "rnalce07":
			return selectSynthesisCard(pc, 7, pc.getAccount().gethero14() > 1, false);
		case "rnalce08":
			return selectSynthesisCard(pc, 8, pc.getAccount().gethero05() > 1, false);
		case "rnalce09":
			return selectSynthesisCard(pc, 9, pc.getAccount().gethero06() > 1, false);
		case "rnalce10":
			return selectSynthesisCard(pc, 10, pc.getAccount().gethero07() > 1, false);
		case "rnalce11":
			return selectSynthesisCard(pc, 11, pc.getAccount().getInfo_assm_poly() > 1, false);
		case "rnalce12":
			return selectSynthesisCard(pc, 12, pc.getAccount().gethero08() > 1, false);
		case "rnalce13":
			return selectSynthesisCard(pc, 13, pc.getAccount().gethero09() > 1, false);
		case "rnalce14":
			return selectSynthesisCard(pc, 14, pc.getAccount().getInfo_unik_poly() > 1, false);
		case "rnalce15":
			return selectSynthesisCard(pc, 15, pc.getAccount().gethero10() > 1, false);
		case "rnalce16":
			return selectSynthesisCard(pc, 16, pc.getAccount().getInfo_unir_poly() > 1, false);
		case "rnalce17":
			return selectSynthesisCard(pc, 17, pc.getAccount().getInfo_unim_poly() > 1, false);
		case "rnalce18":
			return selectSynthesisCard(pc, 18, pc.getAccount().gethero11() > 1, false);
		case "rnalce19":
			return selectSynthesisCard(pc, 19, pc.getAccount().getInfo_val_poly() > 1, false);
		case "rnalce20":
			return selectSynthesisCard(pc, 20, pc.getAccount().getInfo_larry_poly() > 1, false);
		case "rnalce21":
			return selectSynthesisCard(pc, 21, pc.getAccount().getInfo_gunter_poly() > 1, false);
		case "rnalce22":
			return selectSynthesisCard(pc, 22, pc.getAccount().getInfo_depor_poly() > 1, false);
		case "rnalce23":
			return selectSynthesisCard(pc, 23, pc.getAccount().getInfo_deathred_poly() > 1, false);
		case "rnalce24":
			return selectSynthesisCard(pc, 24, pc.getAccount().getInfo_ecil_poly() > 1, false);
		case "rnalce25":
			return selectSynthesisCard(pc, 25, pc.getAccount().gethero12() > 1, false);
		case "rnalce26":
			return selectSynthesisCard(pc, 26, pc.getAccount().gethero15() > 1, false);
		case "rnalce27":
			return selectSynthesisCard(pc, 27, pc.getAccount().gethero16() > 1, false);
		case "rnalce28":
			return selectSynthesisCard(pc, 28, pc.getAccount().getInfo_yozil_poly() > 1, false);
		case "rnalce29":
			return selectSynthesisCard(pc, 29, pc.getAccount().getInfo_owen_poly() > 1, false);
		case "rnalce30":
			return selectSynthesisCard(pc, 30, pc.getAccount().getInfo_helv_poly() > 1, false);
		case "rnalce31":
			return selectSynthesisCard(pc, 31, pc.getAccount().gethero17() > 1, false);
		case "rnalce32":
			return selectSynthesisCard(pc, 32, pc.getAccount().gethero18() > 1, false);
		case "rnalce33":
			return selectSynthesisCard(pc, 33, pc.getAccount().gethero19() > 1, false);
		case "rnalce34":
			return selectSynthesisCard(pc, 34, pc.getAccount().gethero20() > 1, false);
		case "rnalce35":
			return selectSynthesisCard(pc, 35, pc.getAccount().getInfo_kerep_poly() > 1, false);
		case "rnalce36":
			return selectSynthesisCard(pc, 36, pc.getAccount().getInfo_jowo_poly() > 1, false);
		
	     default: {
	    	
	            return false;
	        }
	     
	    }
		
	}
	
	

    /** Selection is owner-side; preserve the existing fourth-slot replacement policy. */
    static boolean selectSynthesisCard(L1PcInstance pc, int id, boolean available, boolean myth) {
        if (available) {
            if (pc.getAccount().getInfo_card_a() == id || pc.getAccount().getInfo_card_b() == id
                    || pc.getAccount().getInfo_card_c() == id || pc.getAccount().getInfo_card_d() == id) {
                return false;
            }
            if (pc.getAccount().getInfo_card_a() == 0) {
                pc.getAccount().setInfo_card_a(id);
            } else if (pc.getAccount().getInfo_card_b() == 0) {
                pc.getAccount().setInfo_card_b(id);
            } else if (pc.getAccount().getInfo_card_c() == 0) {
                pc.getAccount().setInfo_card_c(id);
            } else {
                pc.getAccount().setInfo_card_d(id);
            }
            if (myth) L1CardC.cardlist(pc);
            else L1CardA.cardlist(pc);
        }
        return true;
    }
}

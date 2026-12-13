// 사용하려는 펫 이름이 이미 등록됐는지 확인한다.
package l1j.server.server.model.character.companion.instance;

import l1j.server.DatabaseFactory;
import l1j.server.server.shared.ObjectWrapper;

public class CompanionNameHandler {
	public static boolean exists_name(String name){
		final ObjectWrapper<Boolean> wrapper = new ObjectWrapper<Boolean>();
		wrapper.value = false;
		try (var connection = DatabaseFactory.getInstance().getConnection();
				var pstm = connection.prepareStatement("select companion_name from companion_instance where lower(companion_name)=?")) {
			pstm.setString(1, name.toLowerCase());
			try (var rs = pstm.executeQuery()) {
				wrapper.value = rs.next();
			}
		} catch (Exception failure) {
			DatabaseFactory.logOperationFailure(CompanionNameHandler.class, "exists_name", failure);
		}
		return wrapper.value;
	}
}

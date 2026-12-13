// 거래 금액에 부과되는 세금의 항목별 금액과 합계를 계산한다.
package l1j.server.server.model;

public class CTaxCalculator {
	private static final int WAR_TAX_RATES = 0;

	private static final int NATIONAL_TAX_RATES = 10;

	private static final int DIAD_TAX_RATES = 10;

	private final int _taxRatesCastle;
	private final int _taxRatesTown;
	private final int _taxRatesWar = WAR_TAX_RATES;

	public CTaxCalculator(int merchantNpcId) {
		_taxRatesCastle = CCastleLocation.getCastleTaxRateByNpcId(merchantNpcId);
		_taxRatesTown = CTownLocation.getTownTaxRateByNpcid(merchantNpcId);
	}

	public int calcTotalTaxPrice(int price) {
		return Math.toIntExact(totalTaxLong(price));
	}

	private long totalTaxLong(int price) {
		return ((long) price * _taxRatesCastle + (long) price * _taxRatesTown
				+ (long) price * WAR_TAX_RATES) / 100L;
	}

	public int calcCastleTaxPrice(int price) {
		return Math.toIntExact((long) price * _taxRatesCastle / 100L - calcNationalTaxPrice(price));
	}

	public int calcNationalTaxPrice(int price) {
		return Math.toIntExact((long) price * _taxRatesCastle / 100L / (100 / NATIONAL_TAX_RATES));
	}

	public int calcTownTaxPrice(int price) {
		return Math.toIntExact((long) price * _taxRatesTown / 100L);
	}

	public int calcWarTaxPrice(int price) {
		return Math.toIntExact((long) price * _taxRatesWar / 100L);
	}

	public int calcDiadTaxPrice(int price) {
		return Math.toIntExact((long) price * _taxRatesWar / 100L / (100 / DIAD_TAX_RATES));
	}

	public int layTax(int price) {
		final long taxed = layTaxLong(price);
		return (int) Math.max(Integer.MIN_VALUE, Math.min(Integer.MAX_VALUE, taxed));
	}

	public long layTaxLong(int price) {
		return (long) price + totalTaxLong(price);
	}
}

package com.donutshop.economy;

import java.util.Locale;

/** Money is stored as whole cents (long) to avoid floating point drift. */
public final class Money {
	private Money() {}

	public static long toCents(double dollars) {
		return Math.round(dollars * 100.0);
	}

	public static String format(long cents) {
		boolean negative = cents < 0;
		long abs = Math.abs(cents);
		double d = abs / 100.0;
		String s;
		if (d >= 1_000_000_000_000.0) s = trim(d / 1_000_000_000_000.0) + "T";
		else if (d >= 1_000_000_000.0) s = trim(d / 1_000_000_000.0) + "B";
		else if (d >= 1_000_000.0) s = trim(d / 1_000_000.0) + "M";
		else if (d >= 1_000.0) s = trim(d / 1_000.0) + "K";
		else if (abs % 100 == 0) s = Long.toString(abs / 100);
		else s = String.format(Locale.ROOT, "%.2f", d);
		return (negative ? "-$" : "$") + s;
	}

	/** Full precision with thousands separators, e.g. $12,345.67 */
	public static String exact(long cents) {
		return (cents < 0 ? "-$" : "$") + String.format(Locale.US, "%,.2f", Math.abs(cents) / 100.0);
	}

	private static String trim(double v) {
		String s = String.format(Locale.ROOT, "%.2f", v);
		if (s.contains(".")) {
			s = s.replaceAll("0+$", "");
			s = s.replaceAll("\\.$", "");
		}
		return s;
	}
}

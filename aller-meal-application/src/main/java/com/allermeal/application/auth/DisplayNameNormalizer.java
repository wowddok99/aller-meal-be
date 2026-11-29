package com.allermeal.application.auth;

public final class DisplayNameNormalizer {
	private DisplayNameNormalizer() { }

	public static String normalize(String input) {
		if (input == null) return null;
		int start = 0, end = input.length();
		while (start < end && isTrimSpace(input.charAt(start))) start++;
		while (end > start && isTrimSpace(input.charAt(end - 1))) end--;
		String name = input.substring(start, end);
		int length = name.codePointCount(0, name.length());
		if (length < 1 || length > 50) throw new InvalidSignupRequestException("표시 이름 길이가 올바르지 않습니다.");
		for (int i = 0; i < name.length();) {
			int cp = name.codePointAt(i);
			if (cp <= 0x1f || (cp >= 0x7f && cp <= 0x9f) || (cp >= 0xd800 && cp <= 0xdfff))
				throw new InvalidSignupRequestException("표시 이름 문자가 올바르지 않습니다.");
			i += Character.charCount(cp);
		}
		return name;
	}

	private static boolean isTrimSpace(char c) {
		return (c >= 0x09 && c <= 0x0d) || c == 0x20 || c == 0xa0 || c == 0x1680
			|| (c >= 0x2000 && c <= 0x200a) || c == 0x2028 || c == 0x2029
			|| c == 0x202f || c == 0x205f || c == 0x3000 || c == 0xfeff;
	}
}

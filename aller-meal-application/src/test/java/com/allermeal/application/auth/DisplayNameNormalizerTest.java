package com.allermeal.application.auth;

import static org.junit.jupiter.api.Assertions.*;

import org.junit.jupiter.api.Test;

final class DisplayNameNormalizerTest {
	@Test void acceptsLegacyNullAndTrimsTheSameUnicodeSpacesAsSignup() {
		assertNull(DisplayNameNormalizer.normalize(null));
		assertEquals("😀한글", DisplayNameNormalizer.normalize(" \u00a0\u1680\u2000\u2028\u2029\u202f\u205f\u3000\ufeff😀한글\ufeff "));
		assertEquals("😀".repeat(50), DisplayNameNormalizer.normalize("😀".repeat(50)));
	}

	@Test void rejectsBlankOverlongControlAndUnpairedSurrogate() {
		for (String invalid : new String[] {" \u00a0\ufeff", "😀".repeat(51), "a\u0001b", "a\u0080b", "\ud800"}) {
			assertThrows(InvalidSignupRequestException.class, () -> DisplayNameNormalizer.normalize(invalid));
		}
	}
}

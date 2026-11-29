package com.allermeal.api.account;

import static org.junit.jupiter.api.Assertions.*;

import com.allermeal.api.account.request.AccountProfileUpdateRequest;
import com.allermeal.application.auth.InvalidSignupRequestException;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.json.JsonMapper;

final class AccountProfileUpdateRequestTest {
	private final JsonMapper json = JsonMapper.builder().build();

	@Test void acceptsStringAndExplicitNull() throws Exception {
		assertEquals(" 새 이름 ", AccountProfileUpdateRequest.fromJson(json.readTree("{\"displayName\":\" 새 이름 \"}")).displayName());
		assertNull(AccountProfileUpdateRequest.fromJson(json.readTree("{\"displayName\":null}")).displayName());
	}

	@Test void rejectsMissingWrongTypeAndOtherProperties() throws Exception {
		for (String body : new String[] {"{}", "null", "[]", "{\"displayName\":42}",
			"{\"displayName\":true}", "{\"displayName\":[]}", "{\"displayName\":{}}",
			"{\"displayName\":\"이름\",\"role\":\"ADMIN\"}"}) {
			assertThrows(InvalidSignupRequestException.class, () -> AccountProfileUpdateRequest.fromJson(json.readTree(body)));
		}
	}
}

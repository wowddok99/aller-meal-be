package com.allermeal.api.account.request;

import com.allermeal.application.auth.InvalidSignupRequestException;
import io.swagger.v3.oas.annotations.media.Schema;
import tools.jackson.databind.JsonNode;

@Schema(additionalProperties = Schema.AdditionalPropertiesValue.FALSE)
public record AccountProfileUpdateRequest(
	@Schema(requiredMode = Schema.RequiredMode.REQUIRED, nullable = true,
		description = "양 끝 공백 제거 후 1~50 Unicode code point. C0/C1 제어문자와 짝 없는 surrogate 불가.")
	String displayName
) {
	public static AccountProfileUpdateRequest fromJson(JsonNode body) {
		if (body == null || !body.isObject() || body.size() != 1 || !body.has("displayName"))
			throw new InvalidSignupRequestException("프로필 수정 요청 형식이 올바르지 않습니다.");
		JsonNode value = body.get("displayName");
		if (value.isNull()) return new AccountProfileUpdateRequest(null);
		if (!value.isTextual()) throw new InvalidSignupRequestException("표시 이름 형식이 올바르지 않습니다.");
		return new AccountProfileUpdateRequest(value.textValue());
	}

	@Override public String toString() { return "AccountProfileUpdateRequest[REDACTED]"; }
}

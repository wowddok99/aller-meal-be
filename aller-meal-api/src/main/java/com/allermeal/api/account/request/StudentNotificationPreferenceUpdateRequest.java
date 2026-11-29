package com.allermeal.api.account.request;

import io.swagger.v3.oas.annotations.media.Schema;
import java.time.LocalTime;

public record StudentNotificationPreferenceUpdateRequest(
	@Schema(requiredMode = Schema.RequiredMode.REQUIRED) Boolean emailEnabled,
	@Schema(requiredMode = Schema.RequiredMode.REQUIRED) LocalTime notificationTime,
	@Schema(requiredMode = Schema.RequiredMode.REQUIRED, allowableValues = "Asia/Seoul") String timezone) {
}

package com.allermeal.api.account.request;

import io.swagger.v3.oas.annotations.media.Schema;
import java.util.UUID;

public record StudentSchoolUpdateRequest(@Schema(requiredMode = Schema.RequiredMode.REQUIRED) UUID schoolId) {
}

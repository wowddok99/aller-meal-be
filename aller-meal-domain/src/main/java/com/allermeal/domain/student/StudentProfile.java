package com.allermeal.domain.student;

import com.allermeal.domain.school.SchoolId;
import com.allermeal.domain.user.UserId;
import java.time.Instant;
import java.util.Objects;
import java.util.UUID;

public record StudentProfile(UUID id, UserId ownerId, SchoolId schoolId, StudentAllergenStatus allergenStatus,
	long version, long contextVersion, Instant allergenUpdatedAt, Instant createdAt, Instant updatedAt) {
	public StudentProfile {
		Objects.requireNonNull(id, "학생 프로필 ID는 null일 수 없습니다.");
		Objects.requireNonNull(ownerId, "소유자 ID는 null일 수 없습니다.");
		Objects.requireNonNull(schoolId, "학교 ID는 null일 수 없습니다.");
		Objects.requireNonNull(allergenStatus, "알레르기 상태는 null일 수 없습니다.");
		Objects.requireNonNull(createdAt, "생성 시각은 null일 수 없습니다.");
		Objects.requireNonNull(updatedAt, "수정 시각은 null일 수 없습니다.");
		if (version < 0 || contextVersion < 0 || updatedAt.isBefore(createdAt))
			throw new IllegalArgumentException("학생 프로필 버전 또는 시각이 올바르지 않습니다.");
	}

	public static StudentProfile create(UserId ownerId, SchoolId schoolId, Instant now) {
		return new StudentProfile(UUID.randomUUID(), ownerId, schoolId, StudentAllergenStatus.UNSET, 0, 0, null, now, now);
	}
}

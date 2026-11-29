package com.allermeal.application.child;

import com.allermeal.domain.child.ChildProfileId;
import com.allermeal.domain.student.StudentAllergenStatus;
import java.util.List;
import java.util.Objects;

public record ChildAllergenResult(ChildProfileId childProfileId, StudentAllergenStatus status, List<Integer> allergenCodes) {

	public ChildAllergenResult {
		Objects.requireNonNull(childProfileId, "자녀 ID는 null일 수 없습니다.");
		Objects.requireNonNull(status, "알레르기 설정 상태는 null일 수 없습니다.");
		allergenCodes = List.copyOf(allergenCodes);
	}
}

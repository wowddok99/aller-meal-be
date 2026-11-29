package com.allermeal.application.port.out.result;

import com.allermeal.domain.student.StudentAllergenStatus;
import java.util.List;
import java.util.Objects;

public record ChildAllergenSetupResult(StudentAllergenStatus status, List<Integer> allergenCodes, long profileVersion) {

	public ChildAllergenSetupResult(StudentAllergenStatus status, List<Integer> allergenCodes) {
		this(status, allergenCodes, 0);
	}

	public ChildAllergenSetupResult {
		Objects.requireNonNull(status);
		allergenCodes = List.copyOf(allergenCodes);
	}
}

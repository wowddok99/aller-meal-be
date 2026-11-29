package com.allermeal.application.student;

import com.allermeal.domain.student.StudentAllergenStatus;
import java.time.Instant;
import java.util.List;

public record StudentAllergenResult(StudentAllergenStatus status, List<Integer> allergenCodes, Instant updatedAt) {
	public StudentAllergenResult { allergenCodes = List.copyOf(allergenCodes); }
}

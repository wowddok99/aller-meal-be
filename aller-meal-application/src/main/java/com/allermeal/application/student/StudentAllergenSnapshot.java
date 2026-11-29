package com.allermeal.application.student;

import com.allermeal.domain.student.StudentProfile;
import java.util.List;

public record StudentAllergenSnapshot(StudentProfile profile, List<Integer> codes) {
	public StudentAllergenSnapshot { codes = List.copyOf(codes); }
}

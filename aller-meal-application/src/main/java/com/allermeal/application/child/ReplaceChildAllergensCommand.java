package com.allermeal.application.child;

import com.allermeal.domain.student.StudentAllergenStatus;
import java.util.List;

public record ReplaceChildAllergensCommand(List<Integer> allergenCodes, StudentAllergenStatus status) {

	public ReplaceChildAllergensCommand {
		try {
			allergenCodes = List.copyOf(allergenCodes);
		} catch (NullPointerException exception) {
			throw new InvalidChildAllergenRequestException();
		}
	}
}

package com.allermeal.application.student;

public final class StudentAllergenSetupRequiredException extends RuntimeException {

	public StudentAllergenSetupRequiredException() {
		super("알레르기 기준이 설정되지 않았습니다.");
	}
}

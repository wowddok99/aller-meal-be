package com.allermeal.application.child;

public final class ChildAllergenSetupRequiredException extends RuntimeException {

	public ChildAllergenSetupRequiredException() {
		super("자녀의 알레르기 기준이 설정되지 않았습니다.");
	}
}

package com.allermeal.application.account;

import com.allermeal.domain.user.UserStatus;
import com.allermeal.domain.user.UserRole;

public record AccountProfileResult(String displayName, String email, UserStatus userStatus, UserRole role, String usageType) {
	public AccountProfileResult(String displayName, String email, UserStatus userStatus, UserRole role) {
		this(displayName, email, userStatus, role, null);
	}
	@Override
	public String toString() { return "AccountProfileResult[REDACTED]"; }
}

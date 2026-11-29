package com.allermeal.api.account;

import com.allermeal.api.account.request.AccountProfileUpdateRequest;
import com.allermeal.api.account.response.AccountProfileResponse;
import com.allermeal.api.auth.AuthenticationFilter;
import com.allermeal.application.account.AccountProfileResult;
import com.allermeal.application.account.AccountProfileService;
import com.allermeal.domain.user.User;
import jakarta.servlet.http.HttpServletRequest;
import java.util.Objects;
import org.springframework.http.CacheControl;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;
import tools.jackson.databind.JsonNode;

@RestController
public class AccountProfileController {
	private final AccountProfileService service;

	public AccountProfileController(AccountProfileService service) { this.service = service; }

	@GetMapping("/api/v1/account/profile")
	public ResponseEntity<AccountProfileResponse> findProfile(HttpServletRequest request) {
		User user = (User) Objects.requireNonNull(request.getAttribute(AuthenticationFilter.AUTHENTICATED_USER_ATTRIBUTE));
		AccountProfileResult profile = service.findProfile(user.id(), user.sessionVersion());
		return response(profile);
	}

	@PatchMapping(path = "/api/v1/account/profile", consumes = MediaType.APPLICATION_JSON_VALUE, produces = MediaType.APPLICATION_JSON_VALUE)
	public ResponseEntity<AccountProfileResponse> updateProfile(HttpServletRequest request,
		@io.swagger.v3.oas.annotations.parameters.RequestBody(content = @io.swagger.v3.oas.annotations.media.Content(
			schema = @io.swagger.v3.oas.annotations.media.Schema(implementation = AccountProfileUpdateRequest.class)))
		@RequestBody JsonNode body) {
		User user = (User) Objects.requireNonNull(request.getAttribute(AuthenticationFilter.AUTHENTICATED_USER_ATTRIBUTE));
		AccountProfileUpdateRequest update = AccountProfileUpdateRequest.fromJson(body);
		return response(service.updateDisplayName(user.id(), user.sessionVersion(), update.displayName()));
	}

	private ResponseEntity<AccountProfileResponse> response(AccountProfileResult profile) {
		return ResponseEntity.ok().cacheControl(CacheControl.noStore())
			.body(new AccountProfileResponse(profile.displayName(), profile.email(), profile.userStatus(), profile.role(), profile.usageType()));
	}
}

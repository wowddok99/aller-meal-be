package com.allermeal.api.account;

import com.allermeal.api.account.request.StudentNotificationPreferenceUpdateRequest;
import com.allermeal.api.account.response.StudentNotificationPreferenceResponse;
import com.allermeal.api.auth.AuthenticationFilter;
import com.allermeal.application.student.InvalidStudentNotificationPreferenceRequestException;
import com.allermeal.application.student.StudentNotificationPreferenceService;
import com.allermeal.domain.user.User;
import jakarta.servlet.http.HttpServletRequest;
import java.util.Objects;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/account/student-profile/notification-preference")
public final class StudentNotificationPreferenceController {
	private final StudentNotificationPreferenceService service;

	public StudentNotificationPreferenceController(StudentNotificationPreferenceService service) {
		this.service = service;
	}

	@GetMapping
	public ResponseEntity<StudentNotificationPreferenceResponse> find(HttpServletRequest request) {
		User user = currentUser(request);
		return ResponseEntity.ok().cacheControl(CacheControl.noStore())
			.body(StudentNotificationPreferenceResponse.from(service.find(user.id(), user.sessionVersion())));
	}

	@PutMapping
	public ResponseEntity<StudentNotificationPreferenceResponse> update(HttpServletRequest request,
		@RequestBody StudentNotificationPreferenceUpdateRequest body) {
		if (body == null) throw new InvalidStudentNotificationPreferenceRequestException();
		User user = currentUser(request);
		return ResponseEntity.ok().cacheControl(CacheControl.noStore())
			.body(StudentNotificationPreferenceResponse.from(service.update(user.id(), user.sessionVersion(),
				body.emailEnabled(), body.notificationTime(), body.timezone())));
	}

	private User currentUser(HttpServletRequest request) {
		return (User) Objects.requireNonNull(request.getAttribute(AuthenticationFilter.AUTHENTICATED_USER_ATTRIBUTE));
	}
}

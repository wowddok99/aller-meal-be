package com.allermeal.api.account;

import com.allermeal.api.auth.AuthenticationFilter;
import com.allermeal.api.notification.response.NotificationHistoryResponse;
import com.allermeal.application.student.StudentNotificationHistoryService;
import com.allermeal.domain.user.User;
import jakarta.servlet.http.HttpServletRequest;
import java.util.Objects;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/account/student-profile/notifications")
public final class StudentNotificationHistoryController {
	private final StudentNotificationHistoryService service;

	public StudentNotificationHistoryController(StudentNotificationHistoryService service) { this.service = service; }

	@GetMapping
	public ResponseEntity<NotificationHistoryResponse> find(HttpServletRequest request,
		@RequestParam(name = "page", defaultValue = "1") int page,
		@RequestParam(name = "pageSize", defaultValue = "20") int pageSize) {
		User user = (User) Objects.requireNonNull(request.getAttribute(AuthenticationFilter.AUTHENTICATED_USER_ATTRIBUTE));
		return ResponseEntity.ok().cacheControl(CacheControl.noStore())
			.body(NotificationHistoryResponse.from(service.find(user.id(), user.sessionVersion(), page, pageSize)));
	}
}

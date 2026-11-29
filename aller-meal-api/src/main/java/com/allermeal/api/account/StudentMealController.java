package com.allermeal.api.account;

import com.allermeal.api.account.response.StudentMealQueryResponse;
import com.allermeal.api.auth.AuthenticationFilter;
import com.allermeal.application.meal.PublicMealCollectionStatus;
import com.allermeal.application.meal.PublicMealQueryService;
import com.allermeal.application.student.StudentMealQueryResult;
import com.allermeal.application.student.StudentMealQueryService;
import com.allermeal.domain.user.User;
import jakarta.servlet.http.HttpServletRequest;
import java.time.LocalDate;
import java.util.Objects;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/account/student-profile/meals")
public class StudentMealController {
	private final StudentMealQueryService service;

	public StudentMealController(StudentMealQueryService service) { this.service = service; }

	@GetMapping("/today")
	public ResponseEntity<StudentMealQueryResponse> findToday(HttpServletRequest request) {
		User user = currentUser(request);
		return response(service.findToday(user.id(), user.sessionVersion()));
	}

	@GetMapping("/{date}")
	public ResponseEntity<StudentMealQueryResponse> findDaily(HttpServletRequest request, @PathVariable LocalDate date) {
		User user = currentUser(request);
		return response(service.findDaily(user.id(), user.sessionVersion(), date));
	}

	@GetMapping("/weekly")
	public ResponseEntity<StudentMealQueryResponse> findWeekly(HttpServletRequest request, @RequestParam LocalDate date) {
		User user = currentUser(request);
		return response(service.findWeekly(user.id(), user.sessionVersion(), date));
	}

	private ResponseEntity<StudentMealQueryResponse> response(StudentMealQueryResult result) {
		if (result.collectionStatus() == PublicMealCollectionStatus.READY) {
			return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(StudentMealQueryResponse.from(result));
		}
		return ResponseEntity.status(HttpStatus.ACCEPTED).cacheControl(CacheControl.noStore())
			.header(HttpHeaders.RETRY_AFTER, String.valueOf(PublicMealQueryService.RETRY_AFTER_SECONDS))
			.body(StudentMealQueryResponse.from(result));
	}

	private User currentUser(HttpServletRequest request) {
		return (User) Objects.requireNonNull(request.getAttribute(AuthenticationFilter.AUTHENTICATED_USER_ATTRIBUTE));
	}
}

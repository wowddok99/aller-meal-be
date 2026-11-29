package com.allermeal.api.error;

import com.allermeal.api.error.response.ApiError;
import com.allermeal.api.error.response.ApiErrorResponse;
import com.allermeal.application.account.AccountWithdrawalConflictException;
import com.allermeal.application.account.AccountProfileWithdrawalPendingException;
import com.allermeal.application.admin.AdminAuthorizationException;
import com.allermeal.application.admin.AdminCollectionJobNotFoundException;
import com.allermeal.application.admin.AdminCollectionJobStateConflictException;
import com.allermeal.application.admin.AdminInvalidCollectionRequestException;
import com.allermeal.application.admin.AdminInvalidNotificationFailureRequestException;
import com.allermeal.application.admin.AdminInvalidUserChangeRequestException;
import com.allermeal.application.admin.AdminInvalidUserQueryRequestException;
import com.allermeal.application.admin.AdminNotificationFailureNotFoundException;
import com.allermeal.application.admin.AdminNotificationReprocessConflictException;
import com.allermeal.application.admin.AdminRecollectionConflictException;
import com.allermeal.application.admin.AdminUserNotFoundException;
import com.allermeal.application.admin.AdminUserStateConflictException;
import com.allermeal.application.admin.InvalidAdminUserRoleChangeException;
import com.allermeal.application.auth.AccountSuspendedException;
import com.allermeal.application.auth.DuplicateEmailException;
import com.allermeal.application.auth.EmailAlreadyVerifiedException;
import com.allermeal.application.auth.EmailNotVerifiedException;
import com.allermeal.application.auth.InvalidEmailVerificationTokenException;
import com.allermeal.application.auth.InvalidLoginCredentialsException;
import com.allermeal.application.auth.InvalidPasswordResetTokenException;
import com.allermeal.application.auth.InvalidSignupRequestException;
import com.allermeal.application.auth.LoginTemporarilyLockedException;
import org.springframework.dao.DataAccessException;
import com.allermeal.application.auth.UnauthorizedAccessException;
import com.allermeal.application.auth.RefreshInProgressException;
import com.allermeal.application.auth.RefreshOperationExpiredException;
import com.allermeal.application.auth.UserEmailNotFoundException;
import com.allermeal.application.child.ChildProfileNotFoundException;
import com.allermeal.application.child.ChildAllergenSetupRequiredException;
import com.allermeal.application.student.StudentAllergenSetupRequiredException;
import com.allermeal.application.child.InvalidChildAllergenRequestException;
import com.allermeal.application.child.InvalidChildNotificationPreferenceRequestException;
import com.allermeal.application.child.InvalidChildProfileRequestException;
import com.allermeal.application.notification.InvalidNotificationHistoryRequestException;
import com.allermeal.application.school.InvalidSchoolSearchRequestException;
import com.allermeal.application.school.NeisApiException;
import com.allermeal.application.school.NeisInvalidResponseException;
import com.allermeal.application.school.SchoolNotFoundException;
import com.allermeal.application.student.InvalidStudentProfileRequestException;
import com.allermeal.application.student.InvalidStudentAllergenRequestException;
import com.allermeal.application.student.InvalidStudentNotificationPreferenceRequestException;
import com.allermeal.application.student.StudentAccessException;
import com.allermeal.application.student.StudentWithdrawalPendingException;
import com.allermeal.application.student.StudentSchoolNotSetException;
import com.allermeal.domain.common.DomainException;
import jakarta.servlet.http.HttpServletRequest;
import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.validation.BindException;
import org.springframework.web.ErrorResponseException;
import org.springframework.web.HttpMediaTypeNotSupportedException;
import org.springframework.web.HttpRequestMethodNotSupportedException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.MissingRequestHeaderException;
import org.springframework.web.bind.MissingServletRequestParameterException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.HandlerMethodValidationException;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import org.springframework.web.servlet.resource.NoResourceFoundException;
import org.springframework.web.util.UrlPathHelper;

@RestControllerAdvice
public final class ApiExceptionHandler {

	private static final Logger log = LoggerFactory.getLogger(ApiExceptionHandler.class);

	@ExceptionHandler(DomainException.class)
	ResponseEntity<ApiErrorResponse> handleDomainException(HttpServletRequest request) {
		return response(HttpStatus.UNPROCESSABLE_ENTITY, "UNPROCESSABLE_ENTITY",
			"요청한 작업을 처리할 수 없습니다.", request);
	}

	@ExceptionHandler(InvalidSchoolSearchRequestException.class)
	ResponseEntity<ApiErrorResponse> handleInvalidSchoolSearchRequest(HttpServletRequest request) {
		return response(HttpStatus.BAD_REQUEST, "INVALID_REQUEST",
			"요청 값이 올바르지 않습니다.", request);
	}

	@ExceptionHandler(InvalidSignupRequestException.class)
	ResponseEntity<ApiErrorResponse> handleInvalidSignupRequest(HttpServletRequest request) {
		return response(HttpStatus.BAD_REQUEST, "INVALID_REQUEST",
			"요청 값이 올바르지 않습니다.", request);
	}

	@ExceptionHandler(DuplicateEmailException.class)
	ResponseEntity<ApiErrorResponse> handleDuplicateEmail(HttpServletRequest request) {
		return response(HttpStatus.CONFLICT, "EMAIL_ALREADY_EXISTS",
			"이미 가입된 이메일입니다.", request);
	}

	@ExceptionHandler(EmailAlreadyVerifiedException.class)
	ResponseEntity<ApiErrorResponse> handleEmailAlreadyVerified(HttpServletRequest request) {
		return response(HttpStatus.CONFLICT, "EMAIL_ALREADY_VERIFIED",
			"이미 인증된 이메일입니다.", request);
	}

	@ExceptionHandler(UserEmailNotFoundException.class)
	ResponseEntity<ApiErrorResponse> handleUserEmailNotFound(HttpServletRequest request) {
		return response(HttpStatus.NOT_FOUND, "RESOURCE_NOT_FOUND",
			"요청한 이메일 계정을 찾을 수 없습니다.", request);
	}

	@ExceptionHandler(InvalidEmailVerificationTokenException.class)
	ResponseEntity<ApiErrorResponse> handleInvalidEmailVerificationToken(HttpServletRequest request) {
		return response(HttpStatus.BAD_REQUEST, "INVALID_EMAIL_VERIFICATION_TOKEN",
			"이메일 인증 링크가 올바르지 않거나 만료되었습니다.", request);
	}

	@ExceptionHandler(InvalidPasswordResetTokenException.class)
	ResponseEntity<ApiErrorResponse> handleInvalidPasswordResetToken(HttpServletRequest request) {
		return response(HttpStatus.BAD_REQUEST, "INVALID_PASSWORD_RESET_TOKEN",
			"비밀번호 재설정 링크가 올바르지 않거나 만료되었습니다.", request);
	}

	@ExceptionHandler(InvalidLoginCredentialsException.class)
	ResponseEntity<ApiErrorResponse> handleInvalidLoginCredentials(HttpServletRequest request) {
		return response(HttpStatus.UNAUTHORIZED, "INVALID_LOGIN_CREDENTIALS",
			"이메일 또는 비밀번호가 올바르지 않습니다.", request);
	}

	@ExceptionHandler(InvalidChildProfileRequestException.class)
	ResponseEntity<ApiErrorResponse> handleInvalidChildProfileRequest(HttpServletRequest request) {
		return response(HttpStatus.BAD_REQUEST, "INVALID_REQUEST", "요청 값이 올바르지 않습니다.", request);
	}

	@ExceptionHandler(InvalidStudentProfileRequestException.class)
	ResponseEntity<ApiErrorResponse> handleInvalidStudentProfileRequest(HttpServletRequest request) {
		return response(HttpStatus.BAD_REQUEST, "INVALID_REQUEST", "요청 값이 올바르지 않습니다.", request);
	}

	@ExceptionHandler(InvalidStudentAllergenRequestException.class)
	ResponseEntity<ApiErrorResponse> handleInvalidStudentAllergenRequest(HttpServletRequest request) {
		return response(HttpStatus.BAD_REQUEST, "INVALID_REQUEST", "요청 값이 올바르지 않습니다.", request);
	}

	@ExceptionHandler(InvalidStudentNotificationPreferenceRequestException.class)
	ResponseEntity<ApiErrorResponse> handleInvalidStudentNotificationPreferenceRequest(HttpServletRequest request) {
		return response(HttpStatus.BAD_REQUEST, "INVALID_REQUEST", "요청 값이 올바르지 않습니다.", request);
	}

	@ExceptionHandler(StudentAccessException.class)
	ResponseEntity<ApiErrorResponse> handleStudentAccess(HttpServletRequest request) {
		return response(HttpStatus.FORBIDDEN, "STUDENT_ACCESS_REQUIRED", "학생 계정으로 로그인해 주세요.", request);
	}

	@ExceptionHandler({StudentWithdrawalPendingException.class, AccountProfileWithdrawalPendingException.class})
	ResponseEntity<ApiErrorResponse> handleStudentWithdrawalPending(HttpServletRequest request) {
		return response(HttpStatus.FORBIDDEN, "ACCOUNT_WITHDRAWAL_PENDING",
			"탈퇴 대기 중에는 탈퇴 조회와 취소만 이용하실 수 있습니다.", request);
	}

	@ExceptionHandler(StudentSchoolNotSetException.class)
	ResponseEntity<ApiErrorResponse> handleStudentSchoolNotSet(HttpServletRequest request) {
		return response(HttpStatus.CONFLICT, "STUDENT_SCHOOL_NOT_SET", "먼저 학교를 선택해 주세요.", request);
	}

	@ExceptionHandler(InvalidChildAllergenRequestException.class)
	ResponseEntity<ApiErrorResponse> handleInvalidChildAllergenRequest(HttpServletRequest request) {
		return response(HttpStatus.BAD_REQUEST, "INVALID_REQUEST", "요청 값이 올바르지 않습니다.", request);
	}

	@ExceptionHandler(StudentAllergenSetupRequiredException.class)
	ResponseEntity<ApiErrorResponse> handleStudentAllergenSetupRequired(HttpServletRequest request) {
		return response(HttpStatus.CONFLICT, "STUDENT_ALLERGEN_SETUP_REQUIRED",
			"알림을 켜려면 알레르기 기준을 먼저 설정해 주세요.", request);
	}

	@ExceptionHandler(ChildAllergenSetupRequiredException.class)
	ResponseEntity<ApiErrorResponse> handleChildAllergenSetupRequired(HttpServletRequest request) {
		return response(HttpStatus.CONFLICT, "CHILD_ALLERGEN_SETUP_REQUIRED",
			"알림을 켜려면 자녀의 알레르기 기준을 먼저 설정해 주세요.", request);
	}

	@ExceptionHandler(InvalidChildNotificationPreferenceRequestException.class)
	ResponseEntity<ApiErrorResponse> handleInvalidChildNotificationPreferenceRequest(HttpServletRequest request) {
		return response(HttpStatus.BAD_REQUEST, "INVALID_REQUEST", "요청 값이 올바르지 않습니다.", request);
	}

	@ExceptionHandler(InvalidNotificationHistoryRequestException.class)
	ResponseEntity<ApiErrorResponse> handleInvalidNotificationHistoryRequest(HttpServletRequest request) {
		return response(HttpStatus.BAD_REQUEST, "INVALID_REQUEST", "요청 값이 올바르지 않습니다.", request);
	}

	@ExceptionHandler(AccountWithdrawalConflictException.class)
	ResponseEntity<ApiErrorResponse> handleAccountWithdrawalConflict(HttpServletRequest request) {
		return response(HttpStatus.CONFLICT, "ACCOUNT_WITHDRAWAL_CONFLICT",
			"탈퇴 상태를 변경할 수 없습니다.", request);
	}

	@ExceptionHandler(ChildProfileNotFoundException.class)
	ResponseEntity<ApiErrorResponse> handleChildProfileNotFound(HttpServletRequest request) {
		return response(HttpStatus.NOT_FOUND, "RESOURCE_NOT_FOUND", "요청한 자녀 정보를 찾을 수 없습니다.", request);
	}

	@ExceptionHandler(LoginTemporarilyLockedException.class)
	ResponseEntity<ApiErrorResponse> handleLoginTemporarilyLocked(HttpServletRequest request) {
		return response(HttpStatus.TOO_MANY_REQUESTS, "LOGIN_TEMPORARILY_LOCKED",
			"로그인 시도가 너무 많습니다. 잠시 후 다시 시도해 주세요.", request);
	}

	@ExceptionHandler(EmailNotVerifiedException.class)
	ResponseEntity<ApiErrorResponse> handleEmailNotVerified(HttpServletRequest request) {
		return response(HttpStatus.FORBIDDEN, "EMAIL_NOT_VERIFIED",
			"이메일 인증 후 이용해 주세요.", request);
	}

	@ExceptionHandler(AccountSuspendedException.class)
	ResponseEntity<ApiErrorResponse> handleAccountSuspended(HttpServletRequest request) {
		return response(HttpStatus.FORBIDDEN, "ACCOUNT_SUSPENDED",
			"계정 이용이 제한되었습니다. 문의가 필요하면 고객 지원에 연락해 주세요.", request);
	}

	@ExceptionHandler(RefreshInProgressException.class)
	ResponseEntity<ApiErrorResponse> handleRefreshInProgress(HttpServletRequest request) {
		return ResponseEntity.status(HttpStatus.CONFLICT).header("Retry-After", "1")
			.cacheControl(org.springframework.http.CacheControl.noStore())
			.body(response(HttpStatus.CONFLICT, "REFRESH_IN_PROGRESS", "로그인 갱신이 진행 중입니다.", request).getBody());
	}

	@ExceptionHandler(RefreshOperationExpiredException.class)
	ResponseEntity<ApiErrorResponse> handleRefreshOperationExpired(HttpServletRequest request) {
		return response(HttpStatus.CONFLICT, "REFRESH_OPERATION_EXPIRED", "로그인 갱신 예약이 만료되었습니다.", request);
	}

	@ExceptionHandler(DataAccessException.class)
	ResponseEntity<ApiErrorResponse> handleDataAccessFailure(HttpServletRequest request) {
		if (UrlPathHelper.defaultInstance.getPathWithinApplication(request).startsWith("/api/v1/auth/")) {
			return response(HttpStatus.SERVICE_UNAVAILABLE, "AUTH_TEMPORARILY_UNAVAILABLE",
				"인증 서비스를 일시적으로 사용할 수 없습니다.", request);
		}
		return response(HttpStatus.SERVICE_UNAVAILABLE, "SERVICE_UNAVAILABLE",
			"서비스를 일시적으로 사용할 수 없습니다.", request);
	}

	@ExceptionHandler(UnauthorizedAccessException.class)
	ResponseEntity<ApiErrorResponse> handleUnauthorizedAccess(HttpServletRequest request) {
		return response(HttpStatus.UNAUTHORIZED, "UNAUTHORIZED",
			"로그인이 필요합니다.", request);
	}

	@ExceptionHandler(AdminAuthorizationException.class)
	ResponseEntity<ApiErrorResponse> handleAdminAuthorization(HttpServletRequest request) {
		return response(HttpStatus.FORBIDDEN, "FORBIDDEN",
			"관리자 권한이 필요합니다.", request);
	}

	@ExceptionHandler(AdminUserNotFoundException.class)
	ResponseEntity<ApiErrorResponse> handleAdminUserNotFound(HttpServletRequest request) {
		return response(HttpStatus.NOT_FOUND, "RESOURCE_NOT_FOUND",
			"요청한 사용자를 찾을 수 없습니다.", request);
	}

	@ExceptionHandler(AdminInvalidUserQueryRequestException.class)
	ResponseEntity<ApiErrorResponse> handleAdminInvalidUserQueryRequest(HttpServletRequest request) {
		return response(HttpStatus.BAD_REQUEST, "INVALID_REQUEST", "요청 값이 올바르지 않습니다.", request);
	}

	@ExceptionHandler(AdminInvalidUserChangeRequestException.class)
	ResponseEntity<ApiErrorResponse> handleAdminInvalidUserChangeRequest(HttpServletRequest request) {
		return response(HttpStatus.BAD_REQUEST, "INVALID_REQUEST", "요청 값이 올바르지 않습니다.", request);
	}

	@ExceptionHandler(AdminUserStateConflictException.class)
	ResponseEntity<ApiErrorResponse> handleAdminUserStateConflict(HttpServletRequest request) {
		return response(HttpStatus.CONFLICT, "USER_STATE_CONFLICT",
			"사용자 상태가 변경되어 요청을 처리할 수 없습니다.", request);
	}

	@ExceptionHandler(InvalidAdminUserRoleChangeException.class)
	ResponseEntity<ApiErrorResponse> handleInvalidAdminUserRoleChange(HttpServletRequest request) {
		return response(HttpStatus.CONFLICT, "INVALID_ADMIN_ROLE_CHANGE",
			"관리자 권한으로 변경할 수 없는 사용자입니다.", request);
	}

	@ExceptionHandler(AdminInvalidCollectionRequestException.class)
	ResponseEntity<ApiErrorResponse> handleAdminInvalidCollectionRequest(HttpServletRequest request) {
		return response(HttpStatus.BAD_REQUEST, "INVALID_REQUEST", "요청 값이 올바르지 않습니다.", request);
	}

	@ExceptionHandler(AdminCollectionJobNotFoundException.class)
	ResponseEntity<ApiErrorResponse> handleAdminCollectionJobNotFound(HttpServletRequest request) {
		return response(HttpStatus.NOT_FOUND, "RESOURCE_NOT_FOUND", "요청한 수집 작업을 찾을 수 없습니다.", request);
	}

	@ExceptionHandler(AdminCollectionJobStateConflictException.class)
	ResponseEntity<ApiErrorResponse> handleCollectionJobStateConflict(HttpServletRequest request) {
		return response(HttpStatus.CONFLICT, "COLLECTION_JOB_STATE_CONFLICT",
			"현재 수집 작업 상태에서는 요청할 수 없습니다. 최신 상태를 확인해 주세요.", request);
	}

	@ExceptionHandler(AdminRecollectionConflictException.class)
	ResponseEntity<ApiErrorResponse> handleAdminRecollectionConflict(HttpServletRequest request) {
		return response(HttpStatus.CONFLICT, "IDEMPOTENCY_KEY_CONFLICT",
			"Idempotency-Key가 다른 수집 요청에 이미 사용되었습니다.", request);
	}

	@ExceptionHandler(AdminInvalidNotificationFailureRequestException.class)
	ResponseEntity<ApiErrorResponse> handleAdminInvalidNotificationFailureRequest(HttpServletRequest request) {
		return response(HttpStatus.BAD_REQUEST, "INVALID_REQUEST", "요청 값이 올바르지 않습니다.", request);
	}

	@ExceptionHandler(AdminNotificationFailureNotFoundException.class)
	ResponseEntity<ApiErrorResponse> handleAdminNotificationFailureNotFound(HttpServletRequest request) {
		return response(HttpStatus.NOT_FOUND, "RESOURCE_NOT_FOUND", "요청한 DLQ 이벤트를 찾을 수 없습니다.", request);
	}

	@ExceptionHandler(AdminNotificationReprocessConflictException.class)
	ResponseEntity<ApiErrorResponse> handleAdminNotificationReprocessConflict(HttpServletRequest request) {
		return response(HttpStatus.CONFLICT, "DLQ_REPROCESS_CONFLICT",
			"DLQ 재처리 요청이 이미 처리되었거나 충돌했습니다.", request);
	}

	@ExceptionHandler(NeisApiException.class)
	ResponseEntity<ApiErrorResponse> handleNeisApi(HttpServletRequest request) {
		return response(HttpStatus.BAD_GATEWAY, "NEIS_API_ERROR",
			"학교 정보 제공 기관 요청에 실패했습니다.", request);
	}

	@ExceptionHandler(NeisInvalidResponseException.class)
	ResponseEntity<ApiErrorResponse> handleNeisInvalidResponse(HttpServletRequest request) {
		return response(HttpStatus.BAD_GATEWAY, "NEIS_INVALID_RESPONSE",
			"학교 정보 제공 기관 응답을 처리할 수 없습니다.", request);
	}

	@ExceptionHandler(NoResourceFoundException.class)
	ResponseEntity<ApiErrorResponse> handleNotFound(HttpServletRequest request) {
		return response(HttpStatus.NOT_FOUND, "RESOURCE_NOT_FOUND",
			"요청한 리소스를 찾을 수 없습니다.", request);
	}

	@ExceptionHandler(SchoolNotFoundException.class)
	ResponseEntity<ApiErrorResponse> handleSchoolNotFound(HttpServletRequest request) {
		return response(HttpStatus.NOT_FOUND, "RESOURCE_NOT_FOUND",
			"요청한 학교를 찾을 수 없습니다.", request);
	}

	@ExceptionHandler({
		MethodArgumentNotValidException.class,
		HandlerMethodValidationException.class,
		BindException.class,
		MissingServletRequestParameterException.class,
		MissingRequestHeaderException.class,
		MethodArgumentTypeMismatchException.class
	})
	ResponseEntity<ApiErrorResponse> handleInvalidRequest(HttpServletRequest request) {
		return response(HttpStatus.BAD_REQUEST, "INVALID_REQUEST",
			"요청 값이 올바르지 않습니다.", request);
	}

	@ExceptionHandler(HttpMessageNotReadableException.class)
	ResponseEntity<ApiErrorResponse> handleMalformedRequest(HttpServletRequest request) {
		return response(HttpStatus.BAD_REQUEST, "MALFORMED_REQUEST",
			"요청 본문 형식이 올바르지 않습니다.", request);
	}

	@ExceptionHandler(HttpRequestMethodNotSupportedException.class)
	ResponseEntity<ApiErrorResponse> handleMethodNotAllowed(HttpServletRequest request) {
		return response(HttpStatus.METHOD_NOT_ALLOWED, "METHOD_NOT_ALLOWED",
			"지원하지 않는 요청 방식입니다.", request);
	}

	@ExceptionHandler(HttpMediaTypeNotSupportedException.class)
	ResponseEntity<ApiErrorResponse> handleMediaTypeNotSupported(HttpServletRequest request) {
		return response(HttpStatus.UNSUPPORTED_MEDIA_TYPE, "UNSUPPORTED_MEDIA_TYPE",
			"지원하지 않는 요청 형식입니다.", request);
	}

	@ExceptionHandler(ErrorResponseException.class)
	ResponseEntity<ApiErrorResponse> handleSpringError(ErrorResponseException exception, HttpServletRequest request) {
		HttpStatus status = HttpStatus.resolve(exception.getStatusCode().value());
		if (status == null || status.is5xxServerError()) {
			return handleUnexpectedException(exception, request);
		}
		return response(status, "INVALID_REQUEST", "요청을 처리할 수 없습니다.", request);
	}

	@ExceptionHandler(Exception.class)
	ResponseEntity<ApiErrorResponse> handleUnexpectedException(Exception exception, HttpServletRequest request) {
		String traceId = traceId(request);
		log.error("예상하지 못한 API 오류가 발생했습니다. traceId={}", traceId, exception);
		return response(HttpStatus.INTERNAL_SERVER_ERROR, "INTERNAL_SERVER_ERROR",
			"서버에서 요청을 처리하지 못했습니다.", traceId);
	}

	private ResponseEntity<ApiErrorResponse> response(
		HttpStatus status,
		String code,
		String message,
		HttpServletRequest request
	) {
		return response(status, code, message, traceId(request));
	}

	private ResponseEntity<ApiErrorResponse> response(HttpStatus status, String code, String message, String traceId) {
		return ResponseEntity.status(status).cacheControl(org.springframework.http.CacheControl.noStore()).body(new ApiErrorResponse(
			new ApiError(code, message, Map.of(), traceId)));
	}

	private String traceId(HttpServletRequest request) {
		return (String) request.getAttribute(TraceIdFilter.TRACE_ID_ATTRIBUTE);
	}
}

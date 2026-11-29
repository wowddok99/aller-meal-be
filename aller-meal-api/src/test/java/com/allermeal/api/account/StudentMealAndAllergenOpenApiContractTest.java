package com.allermeal.api.account;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import com.allermeal.api.openapi.OpenApiConfiguration;
import com.allermeal.application.auth.RefreshService;
import com.allermeal.application.port.out.AccessTokenIssuer;
import com.allermeal.application.port.out.UserRepository;
import com.allermeal.application.student.StudentAllergenService;
import com.allermeal.application.student.StudentMealQueryService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.ImportAutoConfiguration;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springdoc.core.configuration.SpringDocConfiguration;
import org.springdoc.core.properties.SpringDocConfigProperties;
import org.springdoc.webmvc.core.configuration.MultipleOpenApiSupportConfiguration;
import org.springdoc.webmvc.core.configuration.SpringDocWebMvcConfiguration;

@WebMvcTest(controllers = {StudentMealController.class, StudentAllergenController.class})
@AutoConfigureMockMvc(addFilters = false)
@Import(OpenApiConfiguration.class)
@EnableConfigurationProperties(SpringDocConfigProperties.class)
@ImportAutoConfiguration(classes = {SpringDocConfiguration.class, SpringDocWebMvcConfiguration.class, MultipleOpenApiSupportConfiguration.class})
final class StudentMealAndAllergenOpenApiContractTest {
	@Autowired MockMvc mvc;
	@MockitoBean StudentMealQueryService meals;
	@MockitoBean StudentAllergenService allergens;
	@MockitoBean AccessTokenIssuer issuer;
	@MockitoBean UserRepository users;
	@MockitoBean RefreshService refresh;
	@MockitoBean StringRedisTemplate redis;
	@MockitoBean java.time.Clock clock;

	@Test void memberDocumentDescribesStudentMealsAndExplicitAllergenStatus() throws Exception {
		mvc.perform(get("/v3/api-docs/member"))
			.andExpect(status().isOk())
			.andExpect(jsonPath("$.paths['/api/v1/account/student-profile/allergens'].get.operationId").value("getStudentAllergens"))
			.andExpect(jsonPath("$.paths['/api/v1/account/student-profile/allergens'].put.operationId").value("replaceStudentAllergens"))
			.andExpect(jsonPath("$.paths['/api/v1/account/student-profile/allergens'].put.responses['409']").exists())
			.andExpect(jsonPath("$.paths['/api/v1/account/student-profile/meals/today'].get.operationId").value("getStudentTodayMeal"))
			.andExpect(jsonPath("$.paths['/api/v1/account/student-profile/meals/{date}'].get.operationId").value("getStudentDailyMeal"))
			.andExpect(jsonPath("$.paths['/api/v1/account/student-profile/meals/weekly'].get.operationId").value("getStudentWeeklyMeals"))
			.andExpect(jsonPath("$.paths['/api/v1/account/student-profile/meals/today'].get.responses['202'].headers['Retry-After']").exists())
			.andExpect(jsonPath("$.paths['/api/v1/account/student-profile/meals/today'].get.responses['409']").exists())
			.andExpect(jsonPath("$.components.schemas.StudentAllergenUpdateRequest.properties.status.enum",
				org.hamcrest.Matchers.containsInAnyOrder("UNSET", "NONE", "SET")))
			.andExpect(jsonPath("$.components.schemas.StudentMealResponse.properties.riskLevel.type",
				org.hamcrest.Matchers.containsInAnyOrder("string", "null")))
			.andExpect(jsonPath("$.components.schemas.StudentMealQueryResponse.properties.childId").doesNotExist());
	}
}

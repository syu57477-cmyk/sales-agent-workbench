package sales_agent;

import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Transactional
class SalesAgentApplicationTests {

	@Autowired
	private MockMvc mockMvc;

	@Test
	void contextLoads() {
	}

	@Test
	void createsAndFindsCustomerByName() throws Exception {
		mockMvc.perform(post("/api/customers")
				.contentType(MediaType.APPLICATION_JSON)
				.content("""
						{"name":"Alice","email":"alice@example.com","phone":"13800000000","intentionLevel":"high"}
						"""))
				.andExpect(status().isCreated())
				.andExpect(jsonPath("$.id").isNumber())
				.andExpect(jsonPath("$.name").value("Alice"))
				.andExpect(jsonPath("$.email").value("alice@example.com"))
				.andExpect(jsonPath("$.phone").value("13800000000"))
				.andExpect(jsonPath("$.intentionLevel").value("HIGH"));

		mockMvc.perform(get("/api/customers").param("name", "alice"))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$[0].name").value("Alice"))
				.andExpect(jsonPath("$[0].intentionLevel").value("HIGH"));
	}

	@Test
	void returnsNotFoundWhenCustomerIdDoesNotExist() throws Exception {
		mockMvc.perform(get("/api/customers/{id}", Long.MAX_VALUE))
				.andExpect(status().isNotFound());
	}

	@Test
	void returnsBadRequestWhenIntentionLevelIsBlank() throws Exception {
		mockMvc.perform(post("/api/customers")
				.contentType(MediaType.APPLICATION_JSON)
				.content("""
						{"name":"张三","email":"zhangsan@example.com","phone":"13800000000","intentionLevel":" "}
						"""))
				.andExpect(status().isBadRequest());
	}

	@Test
	void returnsBadRequestWhenIntentionLevelIsInvalid() throws Exception {
		mockMvc.perform(post("/api/customers")
				.contentType(MediaType.APPLICATION_JSON)
				.content("""
						{"name":"张三","email":"zhangsan@example.com","phone":"13800000000","intentionLevel":"VERY_HIGH"}
						"""))
				.andExpect(status().isBadRequest());
	}

	@Test
	void returnsPagedCustomersWithTotalsAndStableIdOrder() throws Exception {
		long firstId = createCustomer("Page One", "HIGH");
		long secondId = createCustomer("Page Two", "MEDIUM");
		long thirdId = createCustomer("Page Three", "LOW");

		mockMvc.perform(get("/api/customers").param("page", "0").param("size", "2"))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.items.length()").value(2))
				.andExpect(jsonPath("$.items[0].id").value(firstId))
				.andExpect(jsonPath("$.items[1].id").value(secondId))
				.andExpect(jsonPath("$.page").value(0))
				.andExpect(jsonPath("$.size").value(2))
				.andExpect(jsonPath("$.totalElements").value(3))
				.andExpect(jsonPath("$.totalPages").value(2));

		mockMvc.perform(get("/api/customers").param("page", "1").param("size", "2"))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.items.length()").value(1))
				.andExpect(jsonPath("$.items[0].id").value(thirdId));
	}

	@Test
	void returnsBadRequestForInvalidPageAndSize() throws Exception {
		mockMvc.perform(get("/api/customers").param("page", "-1"))
				.andExpect(status().isBadRequest());
		mockMvc.perform(get("/api/customers").param("size", "0"))
				.andExpect(status().isBadRequest());
		mockMvc.perform(get("/api/customers").param("size", "101"))
				.andExpect(status().isBadRequest());
	}

	@Test
	void updatesCustomerAndNormalizesFields() throws Exception {
		long id = createCustomer("Before", "HIGH");
		mockMvc.perform(put("/api/customers/{id}", id)
				.contentType(MediaType.APPLICATION_JSON)
				.content("""
						{"name":"  After  ","email":"  ","phone":" 13900000000 ","intentionLevel":" medium "}
						"""))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.id").value(id))
				.andExpect(jsonPath("$.name").value("After"))
				.andExpect(jsonPath("$.email").doesNotExist())
				.andExpect(jsonPath("$.phone").value("13900000000"))
				.andExpect(jsonPath("$.intentionLevel").value("MEDIUM"));
	}

	@Test
	void returnsNotFoundWhenUpdatingMissingCustomer() throws Exception {
		mockMvc.perform(put("/api/customers/{id}", Long.MAX_VALUE)
				.contentType(MediaType.APPLICATION_JSON).content(validUpdateJson()))
				.andExpect(status().isNotFound());
	}

	@Test
	void returnsBadRequestForInvalidUpdateIntentionLevel() throws Exception {
		long id = createCustomer("Before", "HIGH");
		mockMvc.perform(put("/api/customers/{id}", id)
				.contentType(MediaType.APPLICATION_JSON)
				.content("""
						{"name":"After","email":null,"phone":null,"intentionLevel":"UNKNOWN"}
						"""))
				.andExpect(status().isBadRequest());
	}

	@Test
	void deletesCustomerAndItCannotBeFoundAgain() throws Exception {
		long id = createCustomer("To Delete", "LOW");
		mockMvc.perform(delete("/api/customers/{id}", id))
				.andExpect(status().isNoContent())
				.andExpect(jsonPath("$").doesNotExist());
		mockMvc.perform(get("/api/customers/{id}", id)).andExpect(status().isNotFound());
	}

	@Test
	void returnsNotFoundWhenDeletingMissingCustomer() throws Exception {
		mockMvc.perform(delete("/api/customers/{id}", Long.MAX_VALUE))
				.andExpect(status().isNotFound());
	}

	private long createCustomer(String name, String intentionLevel) throws Exception {
		String response = mockMvc.perform(post("/api/customers")
				.contentType(MediaType.APPLICATION_JSON)
				.content("""
						{"name":"%s","email":"test@example.com","phone":"13800000000","intentionLevel":"%s"}
						""".formatted(name, intentionLevel)))
				.andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
		return ((Number) JsonPath.read(response, "$.id")).longValue();
	}

	private String validUpdateJson() {
		return """
				{"name":"After","email":"after@example.com","phone":"13900000000","intentionLevel":"MEDIUM"}
				""";
	}

}

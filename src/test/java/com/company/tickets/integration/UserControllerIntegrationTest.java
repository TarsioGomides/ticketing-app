package com.company.tickets.integration;

import com.company.tickets.domain.entity.User;
import com.company.tickets.domain.enums.Role;
import org.junit.jupiter.api.*;
import org.springframework.http.MediaType;

import java.util.Map;

import static org.hamcrest.Matchers.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@DisplayName("UserController — testes de integração")
class UserControllerIntegrationTest extends BaseIntegrationTest {

    private User anaUser;
    private User joaoUser;

    @BeforeEach
    void setUpExtraUsers() {

        anaUser = userRepository.save(User.builder()
                .tenantId(tenant.getId())
                .name("Ana Silva")
                .email("ana@testcorp.com")
                .passwordHash(passwordEncoder.encode("pass"))
                .role(Role.CUSTOMER)
                .active(true).firstAccess(false).build());

        joaoUser = userRepository.save(User.builder()
                .tenantId(tenant.getId())
                .name("João Melo")
                .email("joao@testcorp.com")
                .passwordHash(passwordEncoder.encode("pass"))
                .role(Role.AGENT)
                .active(true).firstAccess(false).build());
    }

    @Nested
    @DisplayName("GET /api/v1/users?search= — busca por termo")
    class SearchTerm {

        @Test
        @DisplayName("search por nome parcial retorna usuário correto")
        void searchByName() throws Exception {
            mockMvc.perform(get("/api/v1/users")
                            .param("search", "Ana")
                            .header("Authorization", tokenFor(adminUser)))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.content[*].name", hasItem("Ana Silva")))
                    .andExpect(jsonPath("$.content[*].name", not(hasItem("João Melo"))));
        }

        @Test
        @DisplayName("search por email parcial retorna usuário correto")
        void searchByEmail() throws Exception {
            mockMvc.perform(get("/api/v1/users")
                            .param("search", "joao@")
                            .header("Authorization", tokenFor(adminUser)))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.content[*].name", hasItem("João Melo")))
                    .andExpect(jsonPath("$.content[*].name", not(hasItem("Ana Silva"))));
        }

        @Test
        @DisplayName("search por domínio retorna todos do domínio")
        void searchByDomain() throws Exception {
            mockMvc.perform(get("/api/v1/users")
                            .param("search", "testcorp.com")
                            .header("Authorization", tokenFor(adminUser)))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.content[*].name", hasItem("Ana Silva")))
                    .andExpect(jsonPath("$.content[*].name", hasItem("João Melo")));
        }

        @Test
        @DisplayName("search case-insensitive — maiúsculas batem com minúsculas")
        void searchCaseInsensitive() throws Exception {
            mockMvc.perform(get("/api/v1/users")
                            .param("search", "ANA SILVA")
                            .header("Authorization", tokenFor(adminUser)))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.content[*].name", hasItem("Ana Silva")));
        }

        @Test
        @DisplayName("search sem match retorna content vazio")
        void searchNoMatch() throws Exception {
            mockMvc.perform(get("/api/v1/users")
                            .param("search", "xyzinexistente999")
                            .header("Authorization", tokenFor(adminUser)))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.content", hasSize(0)))
                    .andExpect(jsonPath("$.totalElements", is(0)));
        }

        @Test
        @DisplayName("search vazio retorna todos os usuários do tenant")
        void searchBlankReturnsAll() throws Exception {
            mockMvc.perform(get("/api/v1/users")
                            .param("search", "")
                            .header("Authorization", tokenFor(adminUser)))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.totalElements", greaterThanOrEqualTo(2)));
        }

        @Test
        @DisplayName("search combinado com role filtra corretamente")
        void searchCombinedWithRole() throws Exception {
            mockMvc.perform(get("/api/v1/users")
                            .param("search", "testcorp.com")
                            .param("role", "AGENT")
                            .header("Authorization", tokenFor(adminUser)))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.content[*].name", hasItem("João Melo")))
                    .andExpect(jsonPath("$.content[*].name", not(hasItem("Ana Silva"))));
        }

        @Test
        @DisplayName("search combinado com active=false retorna apenas inativos")
        void searchCombinedWithActive() throws Exception {

            anaUser.setActive(false);
            userRepository.save(anaUser);

            mockMvc.perform(get("/api/v1/users")
                            .param("search", "testcorp.com")
                            .param("active", "false")
                            .header("Authorization", tokenFor(adminUser)))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.content[*].name", hasItem("Ana Silva")))
                    .andExpect(jsonPath("$.content[*].name", not(hasItem("João Melo"))));
        }

        @Test
        @DisplayName("search não vaza dados de outro tenant")
        void searchDoesNotLeakAcrossTenants() throws Exception {

            var otherTenant = tenantRepository.save(
                    com.company.tickets.domain.entity.Tenant.builder()
                            .name("Other Corp").subdomain("other")
                            .settings(Map.of()).active(true).build());

            userRepository.save(User.builder()
                    .tenantId(otherTenant.getId())
                    .name("Ana Other Tenant")
                    .email("ana@other.com")
                    .passwordHash(passwordEncoder.encode("pass"))
                    .role(Role.CUSTOMER)
                    .active(true).firstAccess(false).build());

            mockMvc.perform(get("/api/v1/users")
                            .param("search", "Ana")
                            .header("Authorization", tokenFor(adminUser)))
                    .andExpect(status().isOk())

                    .andExpect(jsonPath("$.content[*].name", hasItem("Ana Silva")))

                    .andExpect(jsonPath("$.content[*].name", not(hasItem("Ana Other Tenant"))));
        }
    }

    @Nested
    @DisplayName("GET /api/v1/users — controle de acesso")
    class AccessControl {

        @Test
        @DisplayName("ADMIN pode listar usuários")
        void adminCanList() throws Exception {
            mockMvc.perform(get("/api/v1/users")
                            .header("Authorization", tokenFor(adminUser)))
                    .andExpect(status().isOk());
        }

        @Test
        @DisplayName("CUSTOMER não pode listar usuários — 403")
        void customerCannotList() throws Exception {
            mockMvc.perform(get("/api/v1/users")
                            .header("Authorization", tokenFor(customerUser)))
                    .andExpect(status().isForbidden());
        }

        @Test
        @DisplayName("AGENT não pode listar usuários — 403")
        void agentCannotList() throws Exception {
            mockMvc.perform(get("/api/v1/users")
                            .header("Authorization", tokenFor(agentUser)))
                    .andExpect(status().isForbidden());
        }

        @Test
        @DisplayName("MANAGER não pode listar usuários — 403")
        void managerCannotList() throws Exception {
            mockMvc.perform(get("/api/v1/users")
                            .header("Authorization", tokenFor(managerUser)))
                    .andExpect(status().isForbidden());
        }

        @Test
        @DisplayName("sem token retorna 401")
        void noTokenReturns401() throws Exception {
            mockMvc.perform(get("/api/v1/users"))
                    .andExpect(status().isUnauthorized());
        }
    }

    @Nested
    @DisplayName("POST /api/v1/users — criação")
    class CreateUser {

        @Test
        @DisplayName("ADMIN cria usuário com sucesso — 201")
        void adminCreatesUser() throws Exception {
            mockMvc.perform(post("/api/v1/users")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(objectMapper.writeValueAsString(Map.of(
                                    "name", "Novo User",
                                    "email", "novo@testcorp.com",
                                    "password", "Senha@123",
                                    "role", "CUSTOMER"
                            )))
                            .header("Authorization", tokenFor(adminUser)))
                    .andExpect(status().isCreated())
                    .andExpect(jsonPath("$.email", is("novo@testcorp.com")))
                    .andExpect(jsonPath("$.role", is("CUSTOMER")))
                    .andExpect(jsonPath("$.firstAccess", is(true)));
        }

        @Test
        @DisplayName("email duplicado retorna 400")
        void PerfeitoduplicateEmailReturns400() throws Exception {
            mockMvc.perform(post("/api/v1/users")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(objectMapper.writeValueAsString(Map.of(
                                    "name", "Duplicado",
                                    "email", "ana@testcorp.com",
                                    "password", "Senha@123",
                                    "role", "CUSTOMER"
                            )))
                            .header("Auth" +
                                    "" +
                                    "" +
                                    "" +
                                    "orization", tokenFor(adminUser)))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.details[0].message", containsString("Email already in use")));
        }

        @Test
        @DisplayName("ADMIN tenta criar SUPER_ADMIN — 403")
        void adminCannotCreateSuperAdmin() throws Exception {
            mockMvc.perform(post("/api/v1/users")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(objectMapper.writeValueAsString(Map.of(
                                    "name", "Super",
                                    "email", "super@testcorp.com",
                                    "password", "Senha@123",
                                    "role", "SUPER_ADMIN"
                            )))
                            .header("Authorization", tokenFor(adminUser)))
                    .andExpect(status().isForbidden());
        }
    }
}

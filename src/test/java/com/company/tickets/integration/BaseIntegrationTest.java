package com.company.tickets.integration;

import com.company.tickets.domain.entity.Tenant;
import com.company.tickets.domain.entity.User;
import com.company.tickets.domain.enums.Role;
import com.company.tickets.domain.repository.*;
import com.company.tickets.infrastructure.security.JwtService;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.testcontainers.containers.PostgreSQLContainer;

import java.util.Map;

@SpringBootTest
@AutoConfigureMockMvc
public abstract class BaseIntegrationTest {

    static final PostgreSQLContainer<?> postgres = new PostgreSQLContainer<>("postgres:15")
            .withDatabaseName("tickets_it")
            .withUsername("tickets")
            .withPassword("tickets");

    static {
        postgres.start();
    }

    @DynamicPropertySource
    static void configureProperties(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", postgres::getJdbcUrl);
        registry.add("spring.datasource.username", postgres::getUsername);
        registry.add("spring.datasource.password", postgres::getPassword);
        registry.add("spring.flyway.enabled", () -> "true");
        registry.add("spring.jpa.hibernate.ddl-auto", () -> "validate");
        registry.add("storage.upload-dir",
                () -> System.getProperty("java.io.tmpdir") + "/tickets-it-uploads");
    }

    @Autowired
    @Qualifier("asyncExecutor")
    private ThreadPoolTaskExecutor asyncExecutor;

    @Autowired protected MockMvc mockMvc;
    @Autowired protected ObjectMapper objectMapper;
    @Autowired protected TenantRepository tenantRepository;
    @Autowired protected UserRepository userRepository;
    @Autowired protected JwtService jwtService;
    @Autowired protected PasswordEncoder passwordEncoder;

    @Autowired private ApprovalRequestRepository approvalRequestRepository;
    @Autowired private AttachmentRepository attachmentRepository;
    @Autowired private TicketMessageRepository ticketMessageRepository;
    @Autowired private NotificationRepository notificationRepository;
    @Autowired private RefreshTokenRepository refreshTokenRepository;
    @Autowired private TicketRepository ticketRepository;
    @Autowired private CategoryRepository categoryRepository;

    protected Tenant tenant;
    protected User adminUser;
    protected User agentUser;
    protected User customerUser;
    protected User managerUser;

    @BeforeEach
    void setUpBase() throws InterruptedException {

        awaitAsyncTasks();

        approvalRequestRepository.deleteAll();
        attachmentRepository.deleteAll();
        ticketMessageRepository.deleteAll();
        notificationRepository.deleteAll();
        refreshTokenRepository.deleteAll();
        ticketRepository.deleteAll();
        userRepository.deleteAll();
        categoryRepository.deleteAll();
        tenantRepository.deleteAll();

        tenant = tenantRepository.save(Tenant.builder()
                .name("Test Corp").subdomain("testcorp")
                .settings(Map.of()).active(true).build());

        adminUser    = createUser("admin@test.com",    Role.ADMIN);
        agentUser    = createUser("agent@test.com",    Role.AGENT);
        customerUser = createUser("customer@test.com", Role.CUSTOMER);
        managerUser  = createUser("manager@test.com",  Role.MANAGER);
    }

    protected User createUser(String email, Role role) {
        return userRepository.save(User.builder()
                .tenantId(tenant.getId())
                .name(role.name())
                .email(email)
                .passwordHash(passwordEncoder.encode("Admin@123"))
                .role(role)
                .active(true)
                .firstAccess(false)
                .build());
    }

    protected String tokenFor(User user) {
        return "Bearer " + jwtService.generateAccessToken(user);
    }

    private void awaitAsyncTasks() throws InterruptedException {
        long deadline = System.currentTimeMillis() + 5_000;
        while ((asyncExecutor.getActiveCount() > 0 || asyncExecutor.getQueueSize() > 0)
                && System.currentTimeMillis() < deadline) {
            Thread.sleep(50);
        }
    }
}

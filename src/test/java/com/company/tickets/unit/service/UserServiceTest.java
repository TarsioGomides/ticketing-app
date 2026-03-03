package com.company.tickets.unit.service;

import com.company.tickets.application.service.UserService;
import com.company.tickets.domain.entity.User;
import com.company.tickets.domain.enums.Role;
import com.company.tickets.domain.repository.UserRepository;
import com.company.tickets.infrastructure.security.TenantContext;
import com.company.tickets.presentation.dto.request.UserDTOs.CreateUserRequest;
import com.company.tickets.presentation.dto.response.ResponseDTOs.UserResponse;
import com.company.tickets.presentation.exception.BusinessException;
import com.company.tickets.presentation.exception.ForbiddenException;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.mockito.*;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.security.crypto.password.PasswordEncoder;

import java.util.List;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
@DisplayName("UserService")
class UserServiceTest {

    @Mock UserRepository userRepository;
    @Mock PasswordEncoder passwordEncoder;
    @InjectMocks UserService userService;

    @BeforeEach
    void setUp() {
        TenantContext.setCurrentTenant(1L);
        TenantContext.setCurrentUser(100L);
    }

    @AfterEach
    void tearDown() {
        TenantContext.clear();
    }

    @Test
    @DisplayName("create — sucesso: usuário criado com tenantId correto")
    void createSuccess() {
        when(userRepository.existsByEmailAndTenantIdAndDeletedFalse(anyString(), anyLong())).thenReturn(false);
        when(passwordEncoder.encode(anyString())).thenReturn("$hash$");
        when(userRepository.save(any(User.class))).thenAnswer(inv -> {
            User u = inv.getArgument(0);
            u.setId(99L);
            return u;
        });

        UserResponse result = userService.create(
                new CreateUserRequest("John", "john@acme.com", "pass123", null, null, Role.CUSTOMER),
                Role.ADMIN
        );

        assertThat(result.email()).isEqualTo("john@acme.com");
        assertThat(result.role()).isEqualTo(Role.CUSTOMER);
        verify(userRepository).save(argThat(u -> u.getTenantId().equals(1L)));
    }

    @Test
    @DisplayName("create — falha: email duplicado no mesmo tenant")
    void createDuplicateEmail() {
        when(userRepository.existsByEmailAndTenantIdAndDeletedFalse("dup@acme.com", 1L)).thenReturn(true);

        assertThatThrownBy(() -> userService.create(
                new CreateUserRequest("Dup", "dup@acme.com", "pass", null, null, Role.CUSTOMER),
                Role.ADMIN
        )).isInstanceOf(BusinessException.class).hasMessageContaining("Email already in use");
    }

    @Test
    @DisplayName("create — falha: ADMIN não pode criar SUPER_ADMIN")
    void adminCannotCreateSuperAdmin() {
        when(userRepository.existsByEmailAndTenantIdAndDeletedFalse(anyString(), anyLong())).thenReturn(false);

        assertThatThrownBy(() -> userService.create(
                new CreateUserRequest("SA", "sa@acme.com", "pass", null, null, Role.SUPER_ADMIN),
                Role.ADMIN
        )).isInstanceOf(ForbiddenException.class);
    }

    @Test
    @DisplayName("create — sucesso: SUPER_ADMIN pode criar SUPER_ADMIN")
    void superAdminCanCreateSuperAdmin() {
        when(userRepository.existsByEmailAndTenantIdAndDeletedFalse(anyString(), anyLong())).thenReturn(false);
        when(passwordEncoder.encode(anyString())).thenReturn("$hash$");
        when(userRepository.save(any(User.class))).thenAnswer(inv -> {
            User u = inv.getArgument(0);
            u.setId(10L);
            return u;
        });

        UserResponse result = userService.create(
                new CreateUserRequest("SA", "sa@acme.com", "pass", null, null, Role.SUPER_ADMIN),
                Role.SUPER_ADMIN
        );

        assertThat(result.role()).isEqualTo(Role.SUPER_ADMIN);
    }

    @Test
    @DisplayName("delete — soft delete seta deleted=true e active=false")
    void softDelete() {
        User user = User.builder().id(5L).tenantId(1L).name("Test")
                .email("t@t.com").passwordHash("h").role(Role.CUSTOMER).active(true).deleted(false).build();

        when(userRepository.findByIdAndTenantIdAndDeletedFalse(5L, 1L))
                .thenReturn(java.util.Optional.of(user));

        userService.delete(5L);

        verify(userRepository).save(argThat(u -> u.isDeleted() && !u.isActive() && u.getDeletedAt() != null));
    }

    @Nested
    @DisplayName("findAll — busca por termo (search)")
    class FindAllSearchTerm {

        private User userAna;
        private User userJoao;

        @BeforeEach
        void setUpUsers() {
            userAna = User.builder().id(1L).tenantId(1L)
                    .name("Ana Silva").email("ana@acme.com")
                    .passwordHash("h").role(Role.CUSTOMER)
                    .active(true).deleted(false).build();

            userJoao = User.builder().id(2L).tenantId(1L)
                    .name("João Melo").email("joao@acme.com")
                    .passwordHash("h").role(Role.AGENT)
                    .active(true).deleted(false).build();
        }

        @Test
        @DisplayName("search nulo retorna todos (sem filtro de termo)")
        void searchNullReturnsAll() {
            var pageable = PageRequest.of(0, 20);
            when(userRepository.findAll(any(Specification.class), eq(pageable)))
                    .thenReturn(new PageImpl<>(List.of(userAna, userJoao)));

            var result = userService.findAll(null, null, null, null, null, pageable);

            assertThat(result.getContent()).hasSize(2);
        }

        @Test
        @DisplayName("search vazio retorna todos (sem filtro de termo)")
        void searchBlankReturnsAll() {
            var pageable = PageRequest.of(0, 20);
            when(userRepository.findAll(any(Specification.class), eq(pageable)))
                    .thenReturn(new PageImpl<>(List.of(userAna, userJoao)));

            var result = userService.findAll(null, null, "   ", null, null, pageable);

            assertThat(result.getContent()).hasSize(2);
        }

        @Test
        @DisplayName("search por nome parcial retorna match")
        void searchByNamePartial() {
            var pageable = PageRequest.of(0, 20);
            when(userRepository.findAll(any(Specification.class), eq(pageable)))
                    .thenReturn(new PageImpl<>(List.of(userAna)));

            var result = userService.findAll(null, null, "ana", null, null, pageable);

            assertThat(result.getContent()).hasSize(1);
            assertThat(result.getContent().get(0).name()).isEqualTo("Ana Silva");
        }

        @Test
        @DisplayName("search por email parcial retorna match")
        void searchByEmailPartial() {
            var pageable = PageRequest.of(0, 20);
            when(userRepository.findAll(any(Specification.class), eq(pageable)))
                    .thenReturn(new PageImpl<>(List.of(userJoao)));

            var result = userService.findAll(null, null, "joao@", null, null, pageable);

            assertThat(result.getContent()).hasSize(1);
            assertThat(result.getContent().get(0).email()).isEqualTo("joao@acme.com");
        }

        @Test
        @DisplayName("search sem match retorna lista vazia")
        void searchNoMatch() {
            var pageable = PageRequest.of(0, 20);
            when(userRepository.findAll(any(Specification.class), eq(pageable)))
                    .thenReturn(new PageImpl<>(List.of()));

            var result = userService.findAll(null, null, "xyz-inexistente", null, null, pageable);

            assertThat(result.getContent()).isEmpty();
        }

        @Test
        @DisplayName("search pode ser combinado com filtro de role")
        void searchCombinedWithRole() {
            var pageable = PageRequest.of(0, 20);
            when(userRepository.findAll(any(Specification.class), eq(pageable)))
                    .thenReturn(new PageImpl<>(List.of(userJoao)));

            var result = userService.findAll(null, null, "acme", Role.AGENT, null, pageable);

            assertThat(result.getContent()).hasSize(1);
            assertThat(result.getContent().get(0).role()).isEqualTo(Role.AGENT);
        }
    }

    @Nested
    @DisplayName("UserSpecification.searchTerm — lógica da Specification")
    class UserSpecificationSearchTerm {

        @Test
        @DisplayName("termo nulo retorna null (Specification ignorada pelo where().and())")
        void nullTermReturnsNull() {
            var spec = com.company.tickets.infrastructure.persistence.specification
                    .UserSpecification.searchTerm(null);
            assertThat(spec).isNull();
        }

        @Test
        @DisplayName("termo vazio retorna null")
        void blankTermReturnsNull() {
            var spec = com.company.tickets.infrastructure.persistence.specification
                    .UserSpecification.searchTerm("   ");
            assertThat(spec).isNull();
        }

        @Test
        @DisplayName("termo válido retorna Specification não-nula")
        void validTermReturnsSpecification() {
            var spec = com.company.tickets.infrastructure.persistence.specification
                    .UserSpecification.searchTerm("ana");
            assertThat(spec).isNotNull();
        }

        @ParameterizedTest(name = "termo \"{0}\" retorna Specification não-nula")
        @CsvSource({"ana", "ANA", "Ana Silva", "acme.com", "a"})
        @DisplayName("qualquer termo não-vazio retorna Specification")
        void anyNonBlankTermReturnsSpecification(String term) {
            var spec = com.company.tickets.infrastructure.persistence.specification
                    .UserSpecification.searchTerm(term);
            assertThat(spec).isNotNull();
        }
    }
}

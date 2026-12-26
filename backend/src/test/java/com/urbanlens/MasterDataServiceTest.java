package com.urbanlens;

import com.urbanlens.audit.service.AuditService;
import com.urbanlens.category.dto.CategoryDtos.CreateCategoryDepartmentRequest;
import com.urbanlens.category.dto.CategoryDtos.CreateCategoryRequest;
import com.urbanlens.category.entity.Category;
import com.urbanlens.category.entity.CategoryDepartment;
import com.urbanlens.category.repository.CategoryDepartmentJpaRepository;
import com.urbanlens.category.repository.CategoryJpaRepository;
import com.urbanlens.category.service.CategoryService;
import com.urbanlens.common.ApiException;
import com.urbanlens.common.ErrorCode;
import com.urbanlens.department.dto.DepartmentDtos.AddDepartmentMemberRequest;
import com.urbanlens.department.dto.DepartmentDtos.CreateDepartmentRequest;
import com.urbanlens.department.entity.Department;
import com.urbanlens.department.repository.DepartmentJpaRepository;
import com.urbanlens.department.repository.DepartmentMemberJpaRepository;
import com.urbanlens.department.service.DepartmentAdminService;
import com.urbanlens.municipality.dto.MunicipalityDtos.CreateMunicipalAreaRequest;
import com.urbanlens.municipality.dto.MunicipalityDtos.UpdateMunicipalityRequest;
import com.urbanlens.municipality.entity.Municipality;
import com.urbanlens.municipality.repository.MunicipalAreaJpaRepository;
import com.urbanlens.municipality.repository.MunicipalityJpaRepository;
import com.urbanlens.municipality.service.MunicipalityAdminService;
import com.urbanlens.security.AuthPrincipal;
import com.urbanlens.security.Role;
import com.urbanlens.user.entity.UserAccount;
import com.urbanlens.user.repository.UserAccountJpaRepository;
import com.urbanlens.user.repository.UserRoleJpaRepository;
import java.lang.reflect.Field;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class MasterDataServiceTest {
    private static final UUID MUNICIPALITY_ID = UUID.fromString("11111111-1111-1111-1111-111111111111");
    private static final UUID ADMIN_ID = UUID.fromString("22222222-2222-2222-2222-222222222222");
    private static final UUID SESSION_ID = UUID.fromString("33333333-3333-3333-3333-333333333333");
    private static final UUID DEPT_ID = UUID.fromString("44444444-4444-4444-4444-444444444444");
    private static final UUID TRIAGE_ID = UUID.fromString("55555555-5555-5555-5555-555555555555");
    private static final UUID CATEGORY_ID = UUID.fromString("66666666-6666-6666-6666-666666666666");
    private static final UUID OFFICER_ID = UUID.fromString("77777777-7777-7777-7777-777777777777");
    private static final AuthPrincipal ACTOR = new AuthPrincipal(ADMIN_ID, MUNICIPALITY_ID, SESSION_ID);

    @Mock private MunicipalityJpaRepository municipalities;
    @Mock private MunicipalAreaJpaRepository wards;
    @Mock private DepartmentJpaRepository departments;
    @Mock private DepartmentMemberJpaRepository departmentMembers;
    @Mock private UserAccountJpaRepository users;
    @Mock private UserRoleJpaRepository userRoles;
    @Mock private CategoryJpaRepository categories;
    @Mock private CategoryDepartmentJpaRepository mappings;
    @Mock private AuditService audit;

    private MunicipalityAdminService municipalityService;
    private DepartmentAdminService departmentService;
    private CategoryService categoryService;
    private Municipality municipality;

    @BeforeEach
    void setUp() throws Exception {
        municipalityService = new MunicipalityAdminService(municipalities, wards, audit);
        departmentService = new DepartmentAdminService(municipalities, departments, departmentMembers,
                users, userRoles, audit);
        categoryService = new CategoryService(municipalities, categories, departments, mappings, audit, "pilot");
        municipality = instantiate(Municipality.class);
        setField(municipality, "id", MUNICIPALITY_ID);
        setField(municipality, "code", "pilot");
        setField(municipality, "name", "Pilot");
        setField(municipality, "active", true);
    }

    @Test
    void routingResolvesPrimaryDepartmentAndFallsBackToDefaultTriage() throws Exception {
        var category = new Category(municipality, "road_damage", "Road damage", null);
        setField(category, "id", CATEGORY_ID);
        var roads = new Department(municipality, "roads", "Roads");
        setField(roads, "id", DEPT_ID);
        var triage = new Department(municipality, "triage", "General Civic Triage");
        setField(triage, "id", TRIAGE_ID);
        triage.setDefaultTriage(true);

        var primaryMapping = new CategoryDepartment(municipality, category, roads, true);
        when(mappings.findActivePrimaryRoute(MUNICIPALITY_ID, CATEGORY_ID)).thenReturn(Optional.of(primaryMapping));

        var resolved = categoryService.resolveRoutingDepartment(MUNICIPALITY_ID, CATEGORY_ID);
        assertThat(resolved).isPresent();
        assertThat(resolved.get().departmentCode()).isEqualTo("roads");
        assertThat(resolved.get().fallbackToDefaultTriage()).isFalse();

        UUID unmappedCategoryId = UUID.randomUUID();
        when(mappings.findActivePrimaryRoute(MUNICIPALITY_ID, unmappedCategoryId)).thenReturn(Optional.empty());
        when(departments.findByMunicipalityIdAndActiveTrueAndDefaultTriageTrue(MUNICIPALITY_ID))
                .thenReturn(Optional.of(triage));

        var fallback = categoryService.resolveRoutingDepartment(MUNICIPALITY_ID, unmappedCategoryId);
        assertThat(fallback).isPresent();
        assertThat(fallback.get().departmentCode()).isEqualTo("triage");
        assertThat(fallback.get().fallbackToDefaultTriage()).isTrue();

        var nullCategoryFallback = categoryService.resolveRoutingDepartment(MUNICIPALITY_ID, null);
        assertThat(nullCategoryFallback).isPresent();
        assertThat(nullCategoryFallback.get().fallbackToDefaultTriage()).isTrue();
    }

    @Test
    void settingDefaultTriageClearsPreviousAndAudits() throws Exception {
        var triage = new Department(municipality, "triage", "General Triage");
        setField(triage, "id", TRIAGE_ID);
        when(municipalities.findByIdForUpdate(MUNICIPALITY_ID)).thenReturn(Optional.of(municipality));
        when(departments.findByIdAndMunicipalityId(TRIAGE_ID, MUNICIPALITY_ID)).thenReturn(Optional.of(triage));
        when(departments.saveAndFlush(any(Department.class))).thenAnswer(inv -> inv.getArgument(0));

        var response = departmentService.setDefaultTriageDepartment(ACTOR, TRIAGE_ID);
        assertThat(response.defaultTriage()).isTrue();
        verify(departments).clearDefaultTriageExcept(MUNICIPALITY_ID, TRIAGE_ID);
        verify(audit).record(MUNICIPALITY_ID, ADMIN_ID, "department.default_triage_set", "department", TRIAGE_ID);
    }

    @Test
    void deactivatingDefaultTriageClearsDefaultFlagAndAudits() throws Exception {
        var triage = new Department(municipality, "triage", "General Triage");
        setField(triage, "id", TRIAGE_ID);
        triage.setDefaultTriage(true);
        when(departments.findByIdAndMunicipalityId(TRIAGE_ID, MUNICIPALITY_ID)).thenReturn(Optional.of(triage));
        when(departments.saveAndFlush(any(Department.class))).thenAnswer(inv -> inv.getArgument(0));

        var response = departmentService.changeDepartmentStatus(ACTOR, TRIAGE_ID, false);
        assertThat(response.active()).isFalse();
        assertThat(response.defaultTriage()).isFalse();
        verify(audit).record(MUNICIPALITY_ID, ADMIN_ID, "department.deactivated", "department", TRIAGE_ID);
    }

    @Test
    void addingNonOfficerToDepartmentIsRejected() throws Exception {
        var dept = new Department(municipality, "roads", "Roads");
        setField(dept, "id", DEPT_ID);
        var user = new UserAccount("citizen@example.test", "Citizen", "hash", "active");
        setField(user, "id", OFFICER_ID);

        when(departments.findByIdAndMunicipalityId(DEPT_ID, MUNICIPALITY_ID)).thenReturn(Optional.of(dept));
        when(users.findById(OFFICER_ID)).thenReturn(Optional.of(user));
        when(userRoles.existsByMunicipalityIdAndUserIdAndRoleCodeAndActiveTrue(
                MUNICIPALITY_ID, OFFICER_ID, Role.OFFICER.databaseCode())).thenReturn(false);

        assertThatThrownBy(() -> departmentService.addMember(ACTOR, DEPT_ID, new AddDepartmentMemberRequest(OFFICER_ID)))
                .isInstanceOf(ApiException.class)
                .satisfies(ex -> assertThat(((ApiException) ex).status()).isEqualTo(HttpStatus.CONFLICT));
    }

    @Test
    void duplicateDepartmentAndCategoryCodesReturnConflict() {
        when(departments.existsByMunicipalityIdAndCode(MUNICIPALITY_ID, "roads")).thenReturn(true);
        assertThatThrownBy(() -> departmentService.createDepartment(ACTOR, new CreateDepartmentRequest("roads", "Roads")))
                .isInstanceOf(ApiException.class)
                .satisfies(ex -> assertThat(((ApiException) ex).status()).isEqualTo(HttpStatus.CONFLICT));

        when(categories.existsByMunicipalityIdAndCode(MUNICIPALITY_ID, "road_damage")).thenReturn(true);
        assertThatThrownBy(() -> categoryService.createCategory(ACTOR,
                new CreateCategoryRequest("road_damage", "Road damage", null)))
                .isInstanceOf(ApiException.class)
                .satisfies(ex -> assertThat(((ApiException) ex).status()).isEqualTo(HttpStatus.CONFLICT));
    }

    @Test
    void mappingInactiveCategoryOrDepartmentIsRejected() throws Exception {
        var inactiveCategory = new Category(municipality, "old", "Old", null);
        setField(inactiveCategory, "id", CATEGORY_ID);
        inactiveCategory.setActive(false);
        var activeDept = new Department(municipality, "roads", "Roads");
        setField(activeDept, "id", DEPT_ID);

        when(municipalities.findByIdForUpdate(MUNICIPALITY_ID)).thenReturn(Optional.of(municipality));
        when(categories.findByIdAndMunicipalityId(CATEGORY_ID, MUNICIPALITY_ID))
                .thenReturn(Optional.of(inactiveCategory));
        when(departments.findByIdAndMunicipalityId(DEPT_ID, MUNICIPALITY_ID)).thenReturn(Optional.of(activeDept));

        assertThatThrownBy(() -> categoryService.createMapping(ACTOR,
                new CreateCategoryDepartmentRequest(CATEGORY_ID, DEPT_ID, true)))
                .isInstanceOf(ApiException.class)
                .satisfies(ex -> {
                    var api = (ApiException) ex;
                    assertThat(api.status()).isEqualTo(HttpStatus.CONFLICT);
                    assertThat(api.response().error().code()).isEqualTo(ErrorCode.INACTIVE_REFERENCE);
                });
    }

    @Test
    void creatingPrimaryMappingClearsExistingPrimaryAndAudits() throws Exception {
        var category = new Category(municipality, "road_damage", "Road damage", null);
        setField(category, "id", CATEGORY_ID);
        var dept = new Department(municipality, "roads", "Roads");
        setField(dept, "id", DEPT_ID);
        UUID mappingId = UUID.randomUUID();

        when(municipalities.findByIdForUpdate(MUNICIPALITY_ID)).thenReturn(Optional.of(municipality));
        when(municipalities.getReferenceById(MUNICIPALITY_ID)).thenReturn(municipality);
        when(categories.findByIdAndMunicipalityId(CATEGORY_ID, MUNICIPALITY_ID)).thenReturn(Optional.of(category));
        when(departments.findByIdAndMunicipalityId(DEPT_ID, MUNICIPALITY_ID)).thenReturn(Optional.of(dept));
        when(mappings.existsByMunicipalityIdAndCategoryIdAndDepartmentId(MUNICIPALITY_ID, CATEGORY_ID, DEPT_ID))
                .thenReturn(false);
        when(mappings.saveAndFlush(any(CategoryDepartment.class))).thenAnswer(inv -> {
            CategoryDepartment cd = inv.getArgument(0);
            setField(cd, "id", mappingId);
            return cd;
        });

        var created = categoryService.createMapping(ACTOR,
                new CreateCategoryDepartmentRequest(CATEGORY_ID, DEPT_ID, true));
        assertThat(created.primary()).isTrue();
        assertThat(created.departmentCode()).isEqualTo("roads");
        verify(mappings).clearActivePrimaryRouteExcept(eq(MUNICIPALITY_ID), eq(CATEGORY_ID), any(UUID.class));
        verify(audit).record(MUNICIPALITY_ID, ADMIN_ID, "category_department.created",
                "category_department", mappingId);
    }

    @Test
    void wardGeometryValidationRejectsInvalidOrOutOfBoundsBoundaries() {
        String wkt = "MULTIPOLYGON(((0 0,1 0,1 1,0 1,0 0)))";
        when(municipalities.findByIdForUpdate(MUNICIPALITY_ID)).thenReturn(Optional.of(municipality));
        when(wards.existsByMunicipalityIdAndCode(MUNICIPALITY_ID, "ward-9")).thenReturn(false);
        when(municipalities.isValidMultiPolygonWkt(wkt)).thenReturn(true);
        when(municipalities.municipalityCoversWkt(MUNICIPALITY_ID, wkt)).thenReturn(false);

        assertThatThrownBy(() -> municipalityService.createWard(ACTOR,
                new CreateMunicipalAreaRequest("ward-9", "Ward 9", wkt)))
                .isInstanceOf(ApiException.class)
                .satisfies(ex -> assertThat(((ApiException) ex).response().error().code())
                        .isEqualTo(ErrorCode.INVALID_GEOMETRY));

        when(municipalities.isValidMultiPolygonWkt(wkt)).thenReturn(true);
        when(municipalities.boundaryCoversAllActiveWards(MUNICIPALITY_ID, wkt)).thenReturn(false);
        assertThatThrownBy(() -> municipalityService.updateMunicipality(ACTOR,
                new UpdateMunicipalityRequest(null, wkt)))
                .isInstanceOf(ApiException.class)
                .satisfies(ex -> assertThat(((ApiException) ex).response().error().code())
                        .isEqualTo(ErrorCode.INVALID_GEOMETRY));
    }

    private static <T> T instantiate(Class<T> type) throws Exception {
        var ctor = type.getDeclaredConstructor();
        ctor.setAccessible(true);
        return ctor.newInstance();
    }

    private static void setField(Object target, String name, Object value) throws Exception {
        Field field = target.getClass().getDeclaredField(name);
        field.setAccessible(true);
        field.set(target, value);
    }
}

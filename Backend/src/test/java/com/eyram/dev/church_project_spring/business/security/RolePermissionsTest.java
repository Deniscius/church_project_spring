package com.eyram.dev.church_project_spring.business.security;

import com.eyram.dev.church_project_spring.business.entities.User;
import com.eyram.dev.church_project_spring.business.enums.UserRole;
import org.junit.jupiter.api.Test;

import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class RolePermissionsTest {

    @Test
    void secretaryCanManageOperationalRequestsButCannotDeleteThem() {
        assertTrue(RolePermissions.hasPermission(UserRole.SECRETAIRE, Permission.DEMAND_EDIT));
        assertTrue(RolePermissions.hasPermission(UserRole.SECRETAIRE, Permission.PAYMENT_MANAGE));
        assertTrue(RolePermissions.hasPermission(UserRole.SECRETAIRE, Permission.CELEBRATION_SCHEDULE_MANAGE));
        assertFalse(RolePermissions.hasPermission(UserRole.SECRETAIRE, Permission.DEMAND_DELETE));
        assertFalse(RolePermissions.hasPermission(UserRole.SECRETAIRE, Permission.USER_MANAGE));
    }

    @Test
    void cureCanValidateAndMarkCelebrationWithoutEditingDemand() {
        assertTrue(RolePermissions.hasPermission(UserRole.CURE, Permission.DEMAND_VALIDATE));
        assertTrue(RolePermissions.hasPermission(UserRole.CURE, Permission.CELEBRATION_MANAGE));
        assertFalse(RolePermissions.hasPermission(UserRole.CURE, Permission.DEMAND_EDIT));
        assertFalse(RolePermissions.hasPermission(UserRole.CURE, Permission.PAYMENT_MANAGE));
    }

    @Test
    void secretaryPreparesTeamsAndTheClergyValidatesThem() {
        assertTrue(RolePermissions.hasPermission(UserRole.SECRETAIRE, Permission.LITURGY_MANAGE));
        assertFalse(RolePermissions.hasPermission(UserRole.SECRETAIRE, Permission.LITURGY_VALIDATE));
        assertTrue(RolePermissions.hasPermission(UserRole.ADMIN, Permission.LITURGY_MANAGE));
        assertFalse(RolePermissions.hasPermission(UserRole.ADMIN, Permission.LITURGY_VALIDATE));
        for (UserRole role : new UserRole[]{UserRole.CURE, UserRole.VICAIRE}) {
            assertTrue(RolePermissions.hasPermission(role, Permission.LITURGY_MANAGE));
            assertTrue(RolePermissions.hasPermission(role, Permission.LITURGY_VALIDATE));
        }
        assertFalse(RolePermissions.hasPermission(UserRole.COMPTABLE_LOCAL, Permission.LITURGY_MANAGE));
        assertFalse(RolePermissions.hasPermission(UserRole.COMPTABLE, Permission.LITURGY_MANAGE));
    }

    /** Un catéchiste ne voit que l'agenda et son groupe : ni demandes, ni argent, ni comptes. */
    @Test
    void aCatechistOnlyTeachesAndReadsTheAgenda() {
        var allowed = java.util.EnumSet.of(Permission.PROFILE_READ, Permission.AGENDA_READ, Permission.CATECHISM_TEACH);
        for (Permission permission : Permission.values()) {
            assertTrue(RolePermissions.hasPermission(UserRole.CATECHISTE, permission) == allowed.contains(permission), permission.name());
        }
    }

    @Test
    void onlyTheClergyValidatesProgramsAndOnlyTheParishPriestAdmitsToSacraments() {
        for (UserRole role : UserRole.values()) {
            boolean clergy = role == UserRole.CURE || role == UserRole.VICAIRE;
            assertTrue(RolePermissions.hasPermission(role, Permission.PROGRAM_VALIDATE) == clergy, role.name());
            assertTrue(RolePermissions.hasPermission(role, Permission.CATECHISM_ADMIT) == (role == UserRole.CURE), role.name());
        }
    }

    @Test
    void localAccountantRequestsPayoutsWithoutHandlingCashOrBankAccount() {
        assertTrue(RolePermissions.hasPermission(UserRole.COMPTABLE_LOCAL, Permission.DEMAND_AUDIT));
        assertTrue(RolePermissions.hasPermission(UserRole.COMPTABLE_LOCAL, Permission.TREASURY_READ));
        assertFalse(RolePermissions.hasPermission(UserRole.COMPTABLE_LOCAL, Permission.PAYMENT_MANAGE));
        assertTrue(RolePermissions.hasPermission(UserRole.COMPTABLE_LOCAL, Permission.TREASURY_MANAGE));
        assertFalse(RolePermissions.hasPermission(UserRole.COMPTABLE_LOCAL, Permission.PARISH_SETTINGS_MANAGE));
        assertFalse(RolePermissions.hasPermission(UserRole.COMPTABLE_LOCAL, Permission.USER_MANAGE));
        assertFalse(RolePermissions.hasPermission(UserRole.COMPTABLE_LOCAL, Permission.PAYOUT_MANAGE));
    }

    @Test
    void parishLeadersReadTheHistoryButTheSecretaryDoesNot() {
        for (UserRole role : new UserRole[]{UserRole.ADMIN, UserRole.CURE, UserRole.COMPTABLE_LOCAL}) {
            assertTrue(RolePermissions.hasPermission(role, Permission.PARISH_HISTORY_READ));
            assertFalse(RolePermissions.hasPermission(role, Permission.ADMINISTRATIVE_AUDIT_READ));
        }
        assertFalse(RolePermissions.hasPermission(UserRole.SECRETAIRE, Permission.PARISH_HISTORY_READ));
    }

    @Test
    void parishAdminSetsBankAccountButNeitherRequestsNorExecutesPayouts() {
        assertTrue(RolePermissions.hasPermission(UserRole.ADMIN, Permission.USER_MANAGE));
        assertTrue(RolePermissions.hasPermission(UserRole.ADMIN, Permission.RECEIPT_MANAGE));
        assertTrue(RolePermissions.hasPermission(UserRole.ADMIN, Permission.TREASURY_READ));
        assertTrue(RolePermissions.hasPermission(UserRole.ADMIN, Permission.PARISH_SETTINGS_MANAGE));
        assertFalse(RolePermissions.hasPermission(UserRole.ADMIN, Permission.TREASURY_MANAGE));
        assertTrue(RolePermissions.hasPermission(UserRole.ADMIN, Permission.SUBSCRIPTION_CHECKOUT));
        assertTrue(RolePermissions.hasPermission(UserRole.ADMIN, Permission.CHOIR_MANAGE));
        assertTrue(RolePermissions.hasPermission(UserRole.ADMIN, Permission.CHOIR_INVITE));
        assertFalse(RolePermissions.hasPermission(UserRole.ADMIN, Permission.PAYOUT_MANAGE));
        assertFalse(RolePermissions.hasPermission(UserRole.ADMIN, Permission.SUBSCRIPTION_MANAGE));
        assertFalse(RolePermissions.hasPermission(UserRole.ADMIN, Permission.SAAS_PLAN_MANAGE));
    }

    @Test
    void platformAccountantExecutesFinancialOperationsWithoutSystemAdministration() {
        assertTrue(RolePermissions.hasPermission(UserRole.COMPTABLE, Permission.FINANCE_READ));
        assertTrue(RolePermissions.hasPermission(UserRole.COMPTABLE, Permission.PAYOUT_MANAGE));
        assertTrue(RolePermissions.hasPermission(UserRole.COMPTABLE, Permission.SUBSCRIPTION_CHECKOUT));
        assertTrue(RolePermissions.hasPermission(UserRole.COMPTABLE, Permission.SUBSCRIPTION_ACTIVATE));
        assertTrue(RolePermissions.hasPermission(UserRole.COMPTABLE, Permission.SUBSCRIPTION_MANAGE));
        assertTrue(RolePermissions.hasPermission(UserRole.COMPTABLE, Permission.PARISH_REGISTRATION_MANAGE));
        assertTrue(RolePermissions.hasPermission(UserRole.COMPTABLE, Permission.SCHEDULE_MANAGE));
        assertFalse(RolePermissions.hasPermission(UserRole.COMPTABLE, Permission.USER_MANAGE));
        assertFalse(RolePermissions.hasPermission(UserRole.COMPTABLE, Permission.SAAS_PLAN_MANAGE));
    }

    @Test
    void superAdminCanApproveAndActivateOnboardingButCannotExecutePayoutOrLifecycleChanges() {
        assertTrue(RolePermissions.hasPermission(UserRole.SUPER_ADMIN, Permission.PARISH_REGISTRATION_MANAGE));
        assertTrue(RolePermissions.hasPermission(UserRole.SUPER_ADMIN, Permission.SUBSCRIPTION_ACTIVATE));
        assertTrue(RolePermissions.hasPermission(UserRole.SUPER_ADMIN, Permission.SAAS_PLAN_MANAGE));
        assertFalse(RolePermissions.hasPermission(UserRole.SUPER_ADMIN, Permission.PAYOUT_MANAGE));
        assertFalse(RolePermissions.hasPermission(UserRole.SUPER_ADMIN, Permission.SUBSCRIPTION_CHECKOUT));
        assertFalse(RolePermissions.hasPermission(UserRole.SUPER_ADMIN, Permission.SUBSCRIPTION_MANAGE));
    }

    @Test
    void principalContainsRoleAndGranularAuthorities() {
        User user = new User();
        user.setPublicId(UUID.randomUUID());
        user.setNom("Test");
        user.setPrenom("Admin");
        user.setUsername("admin-test");
        user.setPassword("encoded");
        user.setRole(UserRole.ADMIN);
        user.setIsActive(true);
        user.setIsGlobal(false);

        UserDetailsImpl principal = UserDetailsImpl.build(user, 42L);
        Set<String> authorities = principal.getAuthorities().stream()
                .map(authority -> authority.getAuthority())
                .collect(Collectors.toSet());

        assertTrue(authorities.contains("ROLE_ADMIN"));
        assertFalse(authorities.contains(Permission.DEMAND_EDIT.authority()));
        assertTrue(authorities.contains(Permission.USER_MANAGE.authority()));
        assertTrue(authorities.contains(Permission.PARISH_READ.authority()));
        assertTrue(authorities.contains(Permission.TREASURY_READ.authority()));
        assertFalse(authorities.contains(Permission.TREASURY_MANAGE.authority()));
        assertFalse(authorities.contains(Permission.PAYOUT_MANAGE.authority()));
    }
    @Test
    void collectionsHaveDedicatedPermissionsAndNoPlatformValidationBypass() {
        assertTrue(RolePermissions.hasPermission(UserRole.SECRETAIRE, Permission.COLLECTION_WRITE));
        assertFalse(RolePermissions.hasPermission(UserRole.SECRETAIRE, Permission.COLLECTION_VALIDATE));
        assertTrue(RolePermissions.hasPermission(UserRole.COMPTABLE_LOCAL, Permission.COLLECTION_VALIDATE));
        assertFalse(RolePermissions.hasPermission(UserRole.COMPTABLE_LOCAL, Permission.COLLECTION_WRITE));
        assertTrue(RolePermissions.hasPermission(UserRole.CURE, Permission.COLLECTION_CLOSE));
        assertFalse(RolePermissions.hasPermission(UserRole.SUPER_ADMIN, Permission.COLLECTION_VALIDATE));
        assertFalse(RolePermissions.hasPermission(UserRole.COMPTABLE, Permission.COLLECTION_WRITE));
    }

    @Test
    void theVicarHasTheSameRightsAsTheParishPriestExceptAdmittingToSacraments() {
        var expected = java.util.EnumSet.copyOf(RolePermissions.permissionsFor(UserRole.CURE));
        expected.remove(Permission.CATECHISM_ADMIT);
        org.junit.jupiter.api.Assertions.assertEquals(expected, RolePermissions.permissionsFor(UserRole.VICAIRE));
    }

    @Test
    void onlyTheSecretaryHandlesRequestsAndCash() {
        for (UserRole role : UserRole.values()) {
            for (Permission permission : new Permission[]{Permission.DEMAND_EDIT, Permission.DEMAND_DATE_MANAGE, Permission.PAYMENT_MANAGE}) {
                org.junit.jupiter.api.Assertions.assertEquals(role == UserRole.SECRETAIRE, RolePermissions.hasPermission(role, permission), role + " " + permission);
            }
            org.junit.jupiter.api.Assertions.assertEquals(role == UserRole.CURE || role == UserRole.VICAIRE, RolePermissions.hasPermission(role, Permission.DEMAND_VALIDATE), role.name());
            org.junit.jupiter.api.Assertions.assertEquals(role == UserRole.COMPTABLE_LOCAL, RolePermissions.hasPermission(role, Permission.TREASURY_MANAGE), role.name());
            org.junit.jupiter.api.Assertions.assertEquals(role == UserRole.ADMIN, RolePermissions.hasPermission(role, Permission.PAYMENT_DELETE), role.name());
        }
    }
}

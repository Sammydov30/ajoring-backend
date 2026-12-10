package com.ajoring.api.notification;

import com.ajoring.api.TestcontainersConfiguration;
import com.ajoring.api.auth.Role;
import com.ajoring.api.auth.User;
import com.ajoring.api.auth.UserRepository;
import com.ajoring.api.settings.AppSetting;
import com.ajoring.api.settings.AppSettingRepository;
import com.ajoring.api.settings.SettingKey;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;

import java.util.EnumSet;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * In-app notifications, admin broadcasts and push-token registration. Verifies a
 * broadcast fans out one feed entry per targeted user (audience-respecting: a
 * non-member is skipped by ALL_MEMBERS), unread counts and read/read-all,
 * ownership on marking read, that only an admin may broadcast, and that push
 * tokens register idempotently and unregister. Push delivery is disabled, so the
 * test makes no network calls.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
class NotificationIntegrationTest {

    @Autowired MockMvc mockMvc;
    @Autowired ObjectMapper objectMapper;
    @Autowired UserRepository userRepository;
    @Autowired UserNotificationRepository userNotificationRepository;
    @Autowired BroadcastRepository broadcastRepository;
    @Autowired ScheduledBroadcastRepository scheduledBroadcastRepository;
    @Autowired PushTokenRepository pushTokenRepository;
    @Autowired AppSettingRepository appSettingRepository;
    @Autowired BroadcastService broadcastService;
    @Autowired PasswordEncoder passwordEncoder;

    @DynamicPropertySource
    static void props(DynamicPropertyRegistry registry) {
        registry.add("app.auth.login-rate-limit-per-minute", () -> "1000000");
        registry.add("app.notifications.email-enabled", () -> "false");
        registry.add("app.notifications.sms-enabled", () -> "false");
        registry.add("app.push.expo.enabled", () -> "false"); // no network in tests
    }

    @BeforeEach
    void clean() {
        userNotificationRepository.deleteAll();
        broadcastRepository.deleteAll();
        scheduledBroadcastRepository.deleteAll();
        pushTokenRepository.deleteAll();
        // leave no birthday-setting override behind for other tests
        appSettingRepository.findByKey(SettingKey.BROADCASTS_BIRTHDAY_ENABLED.key())
                .ifPresent(appSettingRepository::delete);
    }

    @Test
    void a_broadcast_to_all_members_reaches_each_member_once_and_not_a_non_member() throws Exception {
        String member = approvedMemberToken("notif-member@ajoring.test");
        String admin = adminToken(); // ADMIN + MEMBER role but no member profile -> not an "ALL_MEMBERS" target

        mockMvc.perform(post("/api/v1/broadcasts")
                        .header("Authorization", "Bearer " + admin)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"title\":\"Scheduled maintenance\",\"body\":\"We'll be down 2-3am.\","
                                + "\"category\":\"ANNOUNCEMENT\",\"audience\":\"ALL_MEMBERS\"}"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.recipientCount", org.hamcrest.Matchers.greaterThanOrEqualTo(1)));

        // The member received exactly one (the feed was cleared before this test).
        unread(member, 1);
        // The admin is not a member, so ALL_MEMBERS did not reach them.
        unread(admin, 0);

        String list = mockMvc.perform(get("/api/v1/notifications")
                        .header("Authorization", "Bearer " + member))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[0].title", is("Scheduled maintenance")))
                .andExpect(jsonPath("$.content[0].read", is(false)))
                .andReturn().getResponse().getContentAsString();
        long id = objectMapper.readTree(list).get("content").get(0).get("id").asLong();

        mockMvc.perform(post("/api/v1/notifications/" + id + "/read")
                        .header("Authorization", "Bearer " + member))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.read", is(true)));
        unread(member, 0);
    }

    @Test
    void all_users_audience_reaches_staff_too_and_read_all_clears_the_badge() throws Exception {
        String admin = adminToken();
        approvedMemberToken("notif-allusers@ajoring.test");

        mockMvc.perform(post("/api/v1/broadcasts")
                        .header("Authorization", "Bearer " + admin)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"title\":\"Happy holidays\",\"body\":\"From all of us.\","
                                + "\"category\":\"ANNOUNCEMENT\",\"audience\":\"ALL_USERS\"}"))
                .andExpect(status().isCreated());

        // The admin is a user, so ALL_USERS reached them.
        unread(admin, 1);
        mockMvc.perform(post("/api/v1/notifications/read-all")
                        .header("Authorization", "Bearer " + admin))
                .andExpect(status().isNoContent());
        unread(admin, 0);
    }

    @Test
    void a_non_admin_cannot_broadcast() throws Exception {
        String member = approvedMemberToken("notif-forbidden@ajoring.test");
        mockMvc.perform(post("/api/v1/broadcasts")
                        .header("Authorization", "Bearer " + member)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"title\":\"Hi\",\"body\":\"Hello\",\"category\":\"SYSTEM\",\"audience\":\"ALL_USERS\"}"))
                .andExpect(status().isForbidden());
    }

    @Test
    void a_member_cannot_mark_another_members_notification_read() throws Exception {
        String admin = adminToken();
        String alice = approvedMemberToken("notif-alice@ajoring.test");
        approvedMemberToken("notif-bob@ajoring.test");
        mockMvc.perform(post("/api/v1/broadcasts")
                        .header("Authorization", "Bearer " + admin)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"title\":\"Notice\",\"body\":\"Body\",\"category\":\"SYSTEM\",\"audience\":\"ALL_MEMBERS\"}"))
                .andExpect(status().isCreated());

        String list = mockMvc.perform(get("/api/v1/notifications")
                        .header("Authorization", "Bearer " + alice))
                .andReturn().getResponse().getContentAsString();
        long aliceId = objectMapper.readTree(list).get("content").get(0).get("id").asLong();

        String bob = login("notif-bob@ajoring.test");
        mockMvc.perform(post("/api/v1/notifications/" + aliceId + "/read")
                        .header("Authorization", "Bearer " + bob))
                .andExpect(status().isNotFound());
    }

    @Test
    void push_tokens_register_idempotently_and_unregister() throws Exception {
        String member = approvedMemberToken("notif-push@ajoring.test");
        String token = "ExponentPushToken[abc123]";

        registerToken(member, token);
        registerToken(member, token); // same token again: idempotent
        org.assertj.core.api.Assertions.assertThat(pushTokenRepository.findByToken(token)).isPresent();

        mockMvc.perform(delete("/api/v1/notifications/push-tokens")
                        .header("Authorization", "Bearer " + member)
                        .param("token", token))
                .andExpect(status().isNoContent());
        org.assertj.core.api.Assertions.assertThat(pushTokenRepository.findByToken(token)).isEmpty();
    }

    @Test
    void web_push_is_off_by_default_and_exposes_no_key() throws Exception {
        String member = approvedMemberToken("notif-webcfg@ajoring.test");
        mockMvc.perform(get("/api/v1/notifications/push/config")
                        .header("Authorization", "Bearer " + member))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.enabled", is(false)))
                .andExpect(jsonPath("$.publicKey").doesNotExist());
    }

    @Test
    void a_web_push_subscription_registers_under_the_web_platform() throws Exception {
        String member = approvedMemberToken("notif-websub@ajoring.test");
        String subscription =
                "{\"endpoint\":\"https://push.example.com/ep/abc123\","
                        + "\"keys\":{\"p256dh\":\"BPexampleKey\",\"auth\":\"authSecret\"}}";

        mockMvc.perform(post("/api/v1/notifications/push-tokens")
                        .header("Authorization", "Bearer " + member)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(
                                java.util.Map.of("platform", "WEB", "token", subscription))))
                .andExpect(status().isNoContent());

        var saved = pushTokenRepository.findByToken(subscription);
        org.assertj.core.api.Assertions.assertThat(saved).isPresent();
        org.assertj.core.api.Assertions.assertThat(saved.get().getPlatform()).isEqualTo(PushPlatform.WEB);
    }

    @Test
    void a_due_one_off_scheduled_broadcast_fires_once_then_never_again() throws Exception {
        String admin = adminToken();
        String member = approvedMemberToken("sched-once@ajoring.test");

        String today = java.time.LocalDate.now().toString();
        mockMvc.perform(post("/api/v1/broadcasts/scheduled")
                        .header("Authorization", "Bearer " + admin)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"title\":\"Founders Day\",\"body\":\"Celebrating together.\","
                                + "\"category\":\"ANNOUNCEMENT\",\"audience\":\"ALL_MEMBERS\","
                                + "\"scheduleType\":\"ONCE\",\"sendOn\":\"" + today + "\"}"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.active", is(true)));

        // Not sent until the daily job runs.
        unread(member, 0);

        int fired = broadcastService.runScheduled(java.time.LocalDate.now());
        org.assertj.core.api.Assertions.assertThat(fired).isEqualTo(1);
        unread(member, 1);

        // A second run the same day is a no-op (lastSentOn now set).
        int again = broadcastService.runScheduled(java.time.LocalDate.now());
        org.assertj.core.api.Assertions.assertThat(again).isZero();
        unread(member, 1);
    }

    @Test
    void a_paused_scheduled_broadcast_does_not_fire() throws Exception {
        String admin = adminToken();
        String member = approvedMemberToken("sched-paused@ajoring.test");

        String today = java.time.LocalDate.now().toString();
        String created = mockMvc.perform(post("/api/v1/broadcasts/scheduled")
                        .header("Authorization", "Bearer " + admin)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"title\":\"Maybe\",\"body\":\"Not yet.\",\"category\":\"SYSTEM\","
                                + "\"audience\":\"ALL_MEMBERS\",\"scheduleType\":\"ONCE\",\"sendOn\":\"" + today + "\"}"))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        long id = objectMapper.readTree(created).get("id").asLong();

        mockMvc.perform(post("/api/v1/broadcasts/scheduled/" + id + "/toggle")
                        .header("Authorization", "Bearer " + admin)
                        .param("active", "false"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.active", is(false)));

        org.assertj.core.api.Assertions.assertThat(broadcastService.runScheduled(java.time.LocalDate.now())).isZero();
        unread(member, 0);
    }

    @Test
    void a_one_off_scheduled_broadcast_without_a_date_is_rejected() throws Exception {
        String admin = adminToken();
        mockMvc.perform(post("/api/v1/broadcasts/scheduled")
                        .header("Authorization", "Bearer " + admin)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"title\":\"No date\",\"body\":\"x\",\"category\":\"SYSTEM\","
                                + "\"audience\":\"ALL_USERS\",\"scheduleType\":\"ONCE\"}"))
                .andExpect(status().isBadRequest());
    }

    @Test
    void a_non_admin_cannot_schedule_a_broadcast() throws Exception {
        String member = approvedMemberToken("sched-forbidden@ajoring.test");
        mockMvc.perform(post("/api/v1/broadcasts/scheduled")
                        .header("Authorization", "Bearer " + member)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"title\":\"Hi\",\"body\":\"x\",\"category\":\"SYSTEM\","
                                + "\"audience\":\"ALL_USERS\",\"scheduleType\":\"ANNUAL\",\"month\":1,\"day\":1}"))
                .andExpect(status().isForbidden());
    }

    @Test
    void birthday_greetings_are_off_by_default_and_sent_only_when_enabled() throws Exception {
        java.time.LocalDate today = java.time.LocalDate.now();
        String dob = "1990-" + String.format("%02d-%02d", today.getMonthValue(), today.getDayOfMonth());
        String member = approvedMemberWithDob("bday@ajoring.test", dob);

        // Off by default: no greeting.
        org.assertj.core.api.Assertions.assertThat(broadcastService.runBirthdays(today)).isZero();
        unread(member, 0);

        // Enable the setting, then the birthday member gets exactly one greeting.
        appSettingRepository.save(AppSetting.of(SettingKey.BROADCASTS_BIRTHDAY_ENABLED.key(), "true", null));
        int sent = broadcastService.runBirthdays(today);
        org.assertj.core.api.Assertions.assertThat(sent).isEqualTo(1);
        unread(member, 1);
    }

    // --- helpers ---

    private void unread(String token, int expected) throws Exception {
        mockMvc.perform(get("/api/v1/notifications/unread-count")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.unread", is(expected)));
    }

    private void registerToken(String token, String pushToken) throws Exception {
        mockMvc.perform(post("/api/v1/notifications/push-tokens")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"platform\":\"EXPO\",\"token\":\"" + pushToken + "\"}"))
                .andExpect(status().isNoContent());
    }

    private String approvedMemberToken(String email) throws Exception {
        return approvedMemberWithDob(email, "1990-01-01");
    }

    private String approvedMemberWithDob(String email, String dateOfBirth) throws Exception {
        register(email);
        String token = login(email);
        String profile = mockMvc.perform(post("/api/v1/members")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"firstName\":\"Test\",\"lastName\":\"User\",\"dateOfBirth\":\"" + dateOfBirth + "\"}"))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        String memberId = objectMapper.readTree(profile).get("publicId").asText();
        mockMvc.perform(post("/api/v1/members/" + memberId + "/approval")
                        .header("Authorization", "Bearer " + adminToken()))
                .andExpect(status().isOk());
        return token;
    }

    private void register(String email) throws Exception {
        mockMvc.perform(post("/api/v1/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"" + email + "\",\"password\":\"Password123\"}"))
                .andExpect(status().isCreated());
    }

    private String login(String email) throws Exception {
        String json = mockMvc.perform(post("/api/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"" + email + "\",\"password\":\"Password123\"}"))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        return objectMapper.readTree(json).get("accessToken").asText();
    }

    private String adminCache;

    private String adminToken() throws Exception {
        if (adminCache != null) return adminCache;
        String email = "notif-admin@ajoring.test";
        if (userRepository.findByEmail(email).isEmpty()) {
            userRepository.save(User.create(email, null, passwordEncoder.encode("Password123"),
                    EnumSet.of(Role.ADMIN, Role.MEMBER)));
        }
        adminCache = login(email);
        return adminCache;
    }

    private static org.hamcrest.Matcher<Object> is(Object v) {
        return org.hamcrest.Matchers.is(v);
    }
}

package ru.locus.assistant;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.core.userdetails.UserDetailsService;
import ru.locus.IntegrationTest;
import ru.locus.LoggedIn;
import ru.locus.TestAccounts;
import ru.locus.TestConversations;
import ru.locus.user.Role;
import ru.locus.user.UserRepository;

/**
 * Разговор вызова берётся из личности, как владелец (ADR-0070; design.md
 * conversation-owns-drafts, Р1): вошедший формой действует без Разговора,
 * вызов с токеном Реплики — в Разговоре, на который токен выпущен. Спека
 * {@code assistant-turns}, сценарий «Токен знает Разговор».
 */
class CurrentConversationTest extends IntegrationTest {

    @Autowired
    private CurrentConversation current;
    @Autowired
    private TurnTokens tokens;
    @Autowired
    private TestAccounts accounts;
    @Autowired
    private TestConversations conversations;
    @Autowired
    private UserRepository users;
    @Autowired
    private UserDetailsService details;

    @AfterEach
    void nobody() {
        LoggedIn.nobody();
    }

    @Test
    void pageCallHasNoConversation() {
        LoggedIn.as(accounts.settled(Role.TEACHER));

        assertThat(current.id()).isEmpty();
    }

    @Test
    void callWithATurnTokenActsInItsConversation() throws Exception {
        TestAccounts.Account teacher = accounts.settled(Role.TEACHER);
        AssistantConversationId conversation = conversations.of(teacher);
        conversations.of(teacher);
        TurnToken token = tokens.issue(teacher.id(), conversation, Duration.ofMinutes(5));
        MockHttpServletRequest request = new MockHttpServletRequest("POST", "/mcp");
        request.addHeader(HttpHeaders.AUTHORIZATION, "Bearer " + token.value());
        AtomicReference<Optional<AssistantConversationId>> seen = new AtomicReference<>();

        new TurnTokenFilter(tokens, users, details)
                .doFilter(request, new MockHttpServletResponse(), (req, res) -> seen.set(current.id()));

        assertThat(seen.get()).contains(conversation);
        assertThat(current.id()).as("после вызова личность снята").isEmpty();
    }
}

package ru.locus.user;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.security.core.Authentication;
import org.springframework.security.web.authentication.RememberMeServices;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestParam;
import ru.locus.Addresses;

/**
 * Страницы учётных записей: смена собственного пароля и — для Администратора —
 * ведение чужих записей.
 *
 * Контроллер тонкий: ни предметной логики, ни проверок прав. Права проверяет
 * {@link UserService} на каждой операции, поэтому отказ происходит одинаково
 * и при переходе по ссылке, и при обращении по прямому адресу
 * (standards.md, «Слои и границы»).
 */
@Controller
public class UserController {

    private final UserService users;
    private final RememberMeServices rememberMe;

    public UserController(UserService users, RememberMeServices rememberMe) {
        this.users = users;
        this.rememberMe = rememberMe;
    }

    @GetMapping(Addresses.PASSWORD_CHANGE)
    public String passwordForm() {
        return "user/password";
    }

    @PostMapping(Addresses.PASSWORD_CHANGE)
    public String changePassword(@RequestParam String currentPassword,
                                 @RequestParam String newPassword,
                                 Model model,
                                 Authentication authentication,
                                 HttpServletRequest request,
                                 HttpServletResponse response) {
        try {
            users.changeOwnPassword(currentPassword, newPassword);
        } catch (WrongPasswordException | IllegalArgumentException refusal) {
            model.addAttribute("error", refusal.getMessage());
            return "user/password";
        }
        // Смена удалила записи всех устройств; это устройство помнит вход
        // заново — иначе вошедший начальным паролем терял бы долгий вход
        // там же, где только что вошёл (ADR-0026, ADR-0067).
        rememberMe.loginSuccess(request, response, authentication);
        return "redirect:" + Addresses.HOME;
    }

    @GetMapping(Addresses.USERS)
    public String list(Model model) {
        model.addAttribute("users", users.all());
        model.addAttribute("roles", Role.values());
        return "user/list";
    }

    @PostMapping(Addresses.USERS)
    public String create(@RequestParam String login, @RequestParam String initialPassword, Model model) {
        try {
            users.create(login, initialPassword);
        } catch (LoginAlreadyTakenException | IllegalArgumentException refusal) {
            model.addAttribute("error", refusal.getMessage());
            return list(model);
        }
        return "redirect:" + Addresses.USERS;
    }

    @PostMapping(Addresses.USERS + "/{id}/roles")
    public String changeRole(@PathVariable long id, @RequestParam Role role, @RequestParam boolean assign) {
        UserId user = new UserId(id);
        if (assign) {
            users.assignRole(user, role);
        } else {
            users.revokeRole(user, role);
        }
        return "redirect:" + Addresses.USERS;
    }

    @PostMapping(Addresses.USERS + "/{id}/password")
    public String resetPassword(@PathVariable long id, @RequestParam String newPassword) {
        users.resetPassword(new UserId(id), newPassword);
        return "redirect:" + Addresses.USERS;
    }

    @PostMapping(Addresses.USERS + "/{id}/logins/end")
    public String endAllLogins(@PathVariable long id) {
        users.endAllLogins(new UserId(id));
        return "redirect:" + Addresses.USERS;
    }
}

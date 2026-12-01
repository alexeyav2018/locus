package ru.locus;

import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;

/**
 * Строка перехода (design.md command-palette, Р1–Р2): одна страница
 * рабочего места, поле и найденное под ним.
 *
 * Страница целая, как все: со скриптом форма отправляется по мере набора,
 * и Unpoly вырезает из ответа блок найденного; без скрипта — кнопкой
 * «Найти». Отбор — в {@link JumpService}, контроллер только передаёт.
 */
@Controller
public class JumpController {

    private final JumpService jumps;

    public JumpController(JumpService jumps) {
        this.jumps = jumps;
    }

    @GetMapping(Addresses.JUMP)
    public String show(@RequestParam(name = "q", required = false) String query, Model model) {
        model.addAttribute("jump", jumps.find(query));
        return "jump";
    }
}

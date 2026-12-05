/*
 * Locus — точечные улучшения поверх серверных страниц (ADR-0020, ADR-0066).
 * Без этого файла каждая страница работает: он ничего не добавляет к функциям,
 * только убирает неудобство. Сборки нет; рядом — только Unpoly, который
 * заменяет панели страницы кусками полных страниц.
 *
 * Поведение двух видов. Слушатели на document (клики, отправка, вставка)
 * видят и вставленные Unpoly элементы сами. Поведение, которое вешается
 * на найденный элемент, объявляется через onEach: enhance(root) подключает
 * его ко всему подходящему внутри root — при загрузке ко всему документу,
 * а после замены панели к вставленному куску (up:fragment:inserted).
 * Иначе подменённая панель молча теряла бы подсказки, закладки и сцены рамок.
 */
(function () {
    'use strict';

    var initializers = [];

    // Объявить поведение элементов по селектору; один элемент — один раз.
    function onEach(selector, init) {
        var done = new WeakSet();
        initializers.push(function (root) {
            var found = Array.from(root.querySelectorAll(selector));
            if (root.matches && root.matches(selector)) {
                found.unshift(root);
            }
            found.forEach(function (element) {
                if (!done.has(element)) {
                    done.add(element);
                    init(element);
                }
            });
        });
    }

    // Подключить объявленное поведение внутри root — в порядке объявления.
    function enhance(root) {
        initializers.forEach(function (run) {
            run(root);
        });
    }

    // 0. Признак «скрипт работает»: по нему показываются кнопки «Отмена» в блоках.
    document.documentElement.classList.add('js');
    document.addEventListener('click', function (event) {
        var close = event.target.closest && event.target.closest('[data-close]');
        if (close) {
            var block = close.closest('details');
            if (block) {
                block.open = false;
                var summary = block.querySelector('summary');
                if (summary) {
                    summary.focus();
                }
            }
        }
    });

    // 1. Подтверждение необратимых действий: <form data-locus-confirm="Это необратимо.">.
    //    Вопрос называет действие словами с кнопки, а текст берёт из атрибута.
    //    Слушатель — в фазе перехвата: форму с up-submit Unpoly отправляет
    //    сам из всплытия и гасит событие для прочих слушателей, но отменённую
    //    (defaultPrevented) не трогает. Без перехвата удаление в подменённой
    //    карточке ушло бы без вопроса. Имя атрибута своё: data-confirm Unpoly
    //    читает как up-confirm и после согласия спросил бы второй раз.
    document.addEventListener('submit', function (event) {
        var form = event.target;
        var note = form.getAttribute && form.getAttribute('data-locus-confirm');
        if (!note) {
            return;
        }
        var label = event.submitter ? event.submitter.textContent.trim() : 'Продолжить';
        if (!window.confirm('«' + label + '». ' + note + ' Продолжить?')) {
            event.preventDefault();
        }
    }, true);

    // 2. Список с множественным выбором: клик по пункту отмечает и снимает его
    //    без Ctrl/⌘ — иначе на компьютере выбор нескольких значений неочевиден.
    onEach('select[multiple]', function (select) {
        select.addEventListener('mousedown', function (event) {
            var option = event.target;
            if (option.tagName !== 'OPTION' || event.shiftKey) {
                return;
            }
            event.preventDefault();
            var top = select.scrollTop;
            option.selected = !option.selected;
            select.scrollTop = top;
            select.dispatchEvent(new Event('change', {bubbles: true}));
        });
        if (!select.parentElement.querySelector('.multi-hint') && !select.closest('[data-no-hint]')) {
            var hint = document.createElement('p');
            hint.className = 'hint multi-hint';
            hint.textContent = 'Можно отметить несколько: нажимайте на нужные пункты.';
            select.insertAdjacentElement('afterend', hint);
        }
    });

    // 3. Выбранный пункт списка с выбором узла виден сразу: прокрутить к нему.
    onEach('select[multiple]', function (select) {
        var chosen = select.querySelector('option:checked');
        if (chosen) {
            select.scrollTop = Math.max(0, chosen.offsetTop - 8);
        }
    });

    // 4. Кнопка отправки не нажимается дважды: загрузка снимков идёт долго,
    //    и повторное нажатие приняло бы Работу второй раз.
    document.addEventListener('submit', function (event) {
        if (event.defaultPrevented) {
            return;
        }
        var form = event.target;
        if (form.method && form.method.toLowerCase() !== 'post') {
            return;
        }
        form.querySelectorAll('button[type=submit]').forEach(function (button) {
            window.setTimeout(function () {
                button.disabled = true;
            }, 0);
        });
    });

    // 5. Сборка PDF Задачи (ADR-0044): загрузить выбранные исходники и двигать
    //    строки. Правил здесь нет: строку рисует сервер фрагментом
    //    problem/assembly :: row, отказ — фрагментом с кодом 422. Токен CSRF
    //    берётся из скрытого поля своей формы.
    function clearRefusal(list) {
        var next = list.nextElementSibling;
        if (next && next.classList.contains('assembly-refusal')) {
            next.remove();
        }
    }

    function showRefusal(list, text) {
        clearRefusal(list);
        var refusal = document.createElement('p');
        refusal.className = 'assembly-refusal';
        refusal.setAttribute('role', 'alert');
        refusal.textContent = text;
        list.after(refusal);
    }

    function insertRow(list, html) {
        var template = document.createElement('template');
        template.innerHTML = html.trim();
        var node = template.content.firstElementChild;
        if (node && node.classList.contains('assembly-refusal')) {
            showRefusal(list, node.textContent);
        } else if (node) {
            clearRefusal(list);
            list.append(node);
        }
    }

    function uploadOne(input, list, file) {
        var body = new FormData();
        body.append('slot', input.dataset.assemblySource);
        body.append('source', file);
        var csrf = input.form.querySelector('input[name="_csrf"]');
        if (csrf) {
            body.append('_csrf', csrf.value);
        }
        return fetch(input.dataset.assemblyUrl, {method: 'POST', body: body, credentials: 'same-origin'})
            .then(function (response) {
                if (response.ok || response.status === 422) {
                    return response.text().then(function (html) {
                        insertRow(list, html);
                    });
                }
                if (response.status === 413) {
                    showRefusal(list, 'Файл «' + file.name + '» слишком велик для сборки');
                } else {
                    showRefusal(list, 'Файл «' + file.name + '» не загрузился (код ' + response.status + ')');
                }
            }, function () {
                showRefusal(list, 'Файл «' + file.name + '» не загрузился: нет связи с сервером');
            });
    }

    onEach('input[data-assembly-source]', function (input) {
        // Поле слота одно (ADR-0049) и носит имя слота, чтобы без скрипта
        // отправиться готовым PDF. Со скриптом файл уходит только в черновик:
        // имя снимается, иначе форма понесла бы его ещё и готовым файлом,
        // и сервер отклонил бы слот с двумя способами сразу.
        input.removeAttribute('name');
        input.multiple = true;
        input.addEventListener('change', function () {
            var list = input.form.querySelector('ol.assembly[data-slot="' + input.dataset.assemblySource + '"]');
            // По одному и по порядку: строки встают в порядке выбора файлов.
            Array.from(input.files).reduce(function (previous, file) {
                return previous.then(function () {
                    return uploadOne(input, list, file);
                });
            }, Promise.resolve()).then(function () {
                input.value = '';
            });
        });
    });

    document.addEventListener('click', function (event) {
        var button = event.target.closest && event.target.closest('button[data-assembly]');
        if (!button) {
            return;
        }
        var row = button.closest('li.assembly-row');
        switch (button.dataset.assembly) {
            case 'up':
                if (row.previousElementSibling) {
                    row.previousElementSibling.before(row);
                }
                break;
            case 'down':
                if (row.nextElementSibling) {
                    row.nextElementSibling.after(row);
                }
                break;
            case 'again':
                row.after(copyOf(row));
                break;
            case 'remove':
                row.remove();
                break;
        }
    });

    // 6. Рамка у строки сборки (ADR-0045): показать страницу черновика и обвести
    //    на ней кусок мышью или пальцем. Скрипт только пишет доли «л;в;ш;в»
    //    в скрытое поле строки; что рамка в пределах страницы и стоит на одной
    //    странице, проверяет сервер. Без скрипта поле пустое — целые страницы.
    var MOST_PAGES_TO_SPLIT = 10;

    function field(row, suffix) {
        return row.querySelector('input[name$="' + suffix + '"]');
    }

    function pageOf(row) {
        return field(row, 'From').value;
    }

    function stageOf(row) {
        return row.querySelector('.crop-stage');
    }

    function note(row, text) {
        var old = row.querySelector('.crop-note');
        if (old) {
            old.remove();
        }
        if (text) {
            var hint = document.createElement('p');
            hint.className = 'hint crop-note';
            hint.textContent = text;
            stageOf(row).before(hint);
        }
    }

    function drawFrame(row) {
        var stage = stageOf(row);
        var frame = stage.querySelector('.crop-frame');
        var parts = field(row, 'Crop').value.split(';').map(Number);
        var whole = parts.length !== 4 || parts.some(isNaN);
        frame.hidden = whole;
        stage.querySelector('.crop-whole').hidden = !whole;
        if (!whole) {
            frame.style.left = parts[0] * 100 + '%';
            frame.style.top = parts[1] * 100 + '%';
            frame.style.width = parts[2] * 100 + '%';
            frame.style.height = parts[3] * 100 + '%';
        }
    }

    function showPage(row) {
        var stage = stageOf(row);
        var image = stage.querySelector('img');
        if (image) {
            image.src = row.dataset.previewUrl + pageOf(row) + (stage.dataset.large ? '?large=true' : '');
        }
    }

    // Масштаб сцены (crop-frame-zoom, design.md, решение 2): при 100 % страница
    // вписана в окно, при большем — холсту задаётся ширина «вписанная × масштаб»,
    // окно прокручивается. Рамка стоит в процентах холста, и масштаб её не сбивает.
    var ZOOM_STEPS = [1, 1.5, 2, 3, 4];
    var HANDLES = ['nw', 'n', 'ne', 'e', 'se', 's', 'sw', 'w'];

    function zoom(row, step) {
        var stage = stageOf(row);
        var viewport = stage.querySelector('.crop-viewport');
        var canvas = stage.querySelector('.crop-canvas');
        var from = parseInt(stage.dataset.zoom || '0', 10);
        var to = Math.min(ZOOM_STEPS.length - 1, Math.max(0, from + step));
        if (from === 0) {
            stage.dataset.fit = canvas.getBoundingClientRect().width;
        }
        var fit = parseFloat(stage.dataset.fit);
        if (to === from || !(fit > 0)) {
            return;
        }
        var middleX = (viewport.scrollLeft + viewport.clientWidth / 2) / viewport.scrollWidth;
        var middleY = (viewport.scrollTop + viewport.clientHeight / 2) / viewport.scrollHeight;
        stage.dataset.zoom = to;
        canvas.classList.toggle('crop-zoomed', to > 0);
        canvas.style.width = to > 0 ? fit * ZOOM_STEPS[to] + 'px' : '';
        if (to > 0 && !stage.dataset.large) {
            stage.dataset.large = 'true';
            showPage(row);
        }
        viewport.scrollLeft = middleX * viewport.scrollWidth - viewport.clientWidth / 2;
        viewport.scrollTop = middleY * viewport.scrollHeight - viewport.clientHeight / 2;
        stage.querySelector('.crop-zoom').textContent = ZOOM_STEPS[to] * 100 + ' %';
        stage.querySelector('[data-crop-zoom="-1"]').disabled = to === 0;
        stage.querySelector('[data-crop-zoom="1"]').disabled = to === ZOOM_STEPS.length - 1;
    }

    // Режим (решение 3): «Рисовать» — касание ставит рамку, «Двигать» —
    // касание прокручивает окно силами браузера, мышь тянет прокрутку скриптом.
    function mode(row, moving) {
        var stage = stageOf(row);
        stage.querySelector('.crop-canvas').classList.toggle('crop-moving', moving);
        stage.querySelectorAll('[data-crop-mode]').forEach(function (button) {
            button.setAttribute('aria-pressed', String((button.dataset.cropMode === 'move') === moving));
        });
    }

    function openStage(row) {
        var stage = stageOf(row);
        if (!stage.firstChild) {
            stage.innerHTML = '<div class="crop-toolbar">'
                + '<button type="button" class="btn-sm" data-crop-zoom="-1" aria-label="Уменьшить" disabled>−</button>'
                + '<span class="crop-zoom" aria-live="polite">100 %</span>'
                + '<button type="button" class="btn-sm" data-crop-zoom="1" aria-label="Увеличить">+</button>'
                + '<span class="crop-mode" role="group" aria-label="Режим">'
                + '<button type="button" class="btn-sm" data-crop-mode="draw" aria-pressed="true">Рисовать</button>'
                + '<button type="button" class="btn-sm" data-crop-mode="move" aria-pressed="false">Двигать</button>'
                + '</span></div>'
                + '<div class="crop-viewport"><div class="crop-canvas">'
                + '<img alt="страница не показывается" draggable="false">'
                + '<div class="crop-frame" hidden>'
                + HANDLES.map(function (handle) {
                    return '<span class="crop-handle" data-handle="' + handle + '"></span>';
                }).join('')
                + '</div></div></div>'
                + '<p class="crop-failed" role="alert" hidden>'
                + 'Сессия истекла или страница недоступна — войдите заново; несохранённое скопируйте</p>'
                + '<p class="hint crop-whole">Рамки нет — берётся вся страница.</p>';
            listenForFrame(row, stage.querySelector('.crop-viewport'), stage.querySelector('.crop-canvas'));
            listenForPage(stage);
        }
        stage.hidden = false;
        showPage(row);
        drawFrame(row);
    }

    // Отказ показа (session-lifetime, design.md, решение 3): сеанс истёк или
    // страница недоступна — вместо окна холста надпись; рамка и строка сборки
    // не трогаются, и показавшаяся позже картинка снимает надпись.
    function listenForPage(stage) {
        var image = stage.querySelector('.crop-canvas img');
        var viewport = stage.querySelector('.crop-viewport');
        var failed = stage.querySelector('.crop-failed');
        image.addEventListener('error', function () {
            viewport.hidden = true;
            failed.hidden = false;
        });
        image.addEventListener('load', function () {
            viewport.hidden = false;
            failed.hidden = true;
        });
    }

    function listenForFrame(row, viewport, canvas) {
        var start = null;
        var drag = null;
        var handle = null;

        function share(event) {
            var box = canvas.getBoundingClientRect();
            return {
                x: Math.min(1, Math.max(0, (event.clientX - box.left) / box.width)),
                y: Math.min(1, Math.max(0, (event.clientY - box.top) / box.height))
            };
        }

        // Рамка из двух противоположных углов: перетянутая через сторону
        // выворачивается, мельче 0,5 % не записывается.
        function put(a, b) {
            var frame = [Math.min(a.x, b.x), Math.min(a.y, b.y),
                Math.abs(b.x - a.x), Math.abs(b.y - a.y)];
            if (frame[2] > 0.005 && frame[3] > 0.005) {
                field(row, 'Crop').value = frame.map(function (value) {
                    return value.toFixed(4);
                }).join(';');
                drawFrame(row);
            }
        }

        // Ручка (решение 4): угол двигает две стороны, сторона — одну;
        // противоположные стороны держатся на месте.
        function pull(event) {
            var point = share(event);
            var a = {x: handle.left, y: handle.top};
            var b = {x: handle.right, y: handle.bottom};
            if (handle.name.indexOf('w') >= 0) {
                a.x = point.x;
            }
            if (handle.name.indexOf('e') >= 0) {
                b.x = point.x;
            }
            if (handle.name.indexOf('n') >= 0) {
                a.y = point.y;
            }
            if (handle.name.indexOf('s') >= 0) {
                b.y = point.y;
            }
            put(a, b);
        }

        canvas.addEventListener('pointerdown', function (event) {
            if (event.button !== 0) {
                return;
            }
            var grip = event.target.closest('.crop-handle');
            if (grip) {
                var parts = field(row, 'Crop').value.split(';').map(Number);
                handle = {name: grip.dataset.handle, left: parts[0], top: parts[1],
                    right: parts[0] + parts[2], bottom: parts[1] + parts[3]};
            } else if (canvas.classList.contains('crop-moving')) {
                if (event.pointerType !== 'mouse') {
                    return;
                }
                drag = {x: event.clientX, y: event.clientY, left: viewport.scrollLeft, top: viewport.scrollTop};
            } else {
                start = share(event);
            }
            event.preventDefault();
            canvas.setPointerCapture(event.pointerId);
        });
        canvas.addEventListener('pointermove', function (event) {
            if (handle) {
                pull(event);
            } else if (drag) {
                viewport.scrollLeft = drag.left - (event.clientX - drag.x);
                viewport.scrollTop = drag.top - (event.clientY - drag.y);
            } else if (start) {
                put(start, share(event));
            }
        });
        ['pointerup', 'pointercancel'].forEach(function (type) {
            canvas.addEventListener(type, function (event) {
                if (type === 'pointerup') {
                    if (handle) {
                        pull(event);
                    } else if (start) {
                        put(start, share(event));
                    }
                }
                start = null;
                drag = null;
                handle = null;
            });
        });
    }

    // Копия строки — без рамки и без открытой сцены: второй кусок той же
    // страницы обводится заново.
    function copyOf(row) {
        var copy = row.cloneNode(true);
        field(copy, 'Crop').value = '';
        var stage = stageOf(copy);
        stage.innerHTML = '';
        stage.hidden = true;
        delete stage.dataset.zoom;
        delete stage.dataset.fit;
        delete stage.dataset.large;
        var hint = copy.querySelector('.crop-note');
        if (hint) {
            hint.remove();
        }
        return copy;
    }

    // «Обвести» на диапазоне разбивает его на постраничные строки: рамка стоит
    // на одной странице, а молча выбросить остальные страницы диапазона нельзя.
    function crop(row) {
        var from = parseInt(field(row, 'From').value, 10);
        var to = parseInt(field(row, 'To').value, 10);
        if (isNaN(from) || isNaN(to) || from >= to) {
            if (!isNaN(from)) {
                field(row, 'To').value = from;
            }
            note(row, '');
            openStage(row);
            return;
        }
        if (to - from + 1 > MOST_PAGES_TO_SPLIT) {
            note(row, 'Обвести можно не больше ' + MOST_PAGES_TO_SPLIT
                + ' страниц за раз: сузьте диапазон «с … по …».');
            return;
        }
        var last = row;
        for (var page = from; page <= to; page++) {
            var single = copyOf(row);
            field(single, 'From').value = page;
            field(single, 'To').value = page;
            last.after(single);
            last = single;
            openStage(single);
        }
        row.remove();
    }

    document.addEventListener('click', function (event) {
        var button = event.target.closest && event.target.closest('button[data-assembly]');
        if (!button) {
            return;
        }
        var row = button.closest('li.assembly-row');
        if (button.dataset.assembly === 'crop') {
            crop(row);
        } else if (button.dataset.assembly === 'whole') {
            field(row, 'Crop').value = '';
            if (!stageOf(row).hidden) {
                drawFrame(row);
            }
        }
    });

    document.addEventListener('click', function (event) {
        var button = event.target.closest && event.target.closest('button[data-crop-zoom], button[data-crop-mode]');
        if (!button) {
            return;
        }
        var row = button.closest('li.assembly-row');
        if (button.dataset.cropZoom) {
            zoom(row, parseInt(button.dataset.cropZoom, 10));
        } else {
            mode(row, button.dataset.cropMode === 'move');
        }
    });

    // Правка «с» или «по» при открытой сцене: рамка от другой страницы
    // бессмысленна — второе поле выравнивается, картинка меняется, рамка снимается.
    document.addEventListener('change', function (event) {
        var input = event.target;
        var row = input.closest && input.closest('li.assembly-row');
        if (!row || !/(From|To)$/.test(input.name) || stageOf(row).hidden) {
            return;
        }
        field(row, /From$/.test(input.name) ? 'To' : 'From').value = input.value;
        field(row, 'Crop').value = '';
        showPage(row);
        drawFrame(row);
    });

    // Форма, перерисованная после отказа, показывает поставленные рамки.
    onEach('li.assembly-row', function (row) {
        if (field(row, 'Crop') && field(row, 'Crop').value) {
            openStage(row);
        }
    });

    // Возврат кнопкой «назад» не должен оставлять кнопки погашенными.
    window.addEventListener('pageshow', function (event) {
        if (event.persisted) {
            document.querySelectorAll('button[type=submit]:disabled').forEach(function (button) {
                button.disabled = false;
            });
        }
    });

    // 7. Уход с несохранённым (intake-unsaved-warning): <form data-unsaved>.
    //    Несохранённое — отличие полей от снимка при загрузке, а не флаг правки:
    //    Рамку, порядок строк и загруженный файл скрипт меняет без событий полей.
    //    data-unsaved="sent" — сервер показал присланное после отказа, несохранено
    //    сразу. Отправка любой формы снимает вопрос: введённое ушло на сервер,
    //    а удаление черновика — решение, что правки не нужны. Снимок берётся
    //    после разделов 5 и 6, когда имена полей файлов сняты и сцены Рамок
    //    открыты; закладки раздела 8 полей формы не меняют.
    function snapshot(form) {
        return Array.from(new FormData(form)).map(function (entry) {
            var value = entry[1] instanceof File ? entry[1].name + ':' + entry[1].size : entry[1];
            return entry[0] + '=' + value;
        }).join('\n');
    }

    var watched = [];
    onEach('form[data-unsaved]', function (form) {
        watched.push({form: form, read: snapshot(form)});
    });
    var submitted = false;

    document.addEventListener('submit', function (event) {
        if (!event.defaultPrevented) {
            submitted = true;
        }
    });

    window.addEventListener('beforeunload', function (event) {
        var unsaved = !submitted && watched.some(function (item) {
            return document.contains(item.form) && item.form.getAttribute('data-unsaved') === 'sent' || snapshot(item.form) !== item.read;
        });
        if (unsaved) {
            event.preventDefault();
            event.returnValue = '';
        }
    });

    // 8. Закладки внутри одной формы (intake-tabs, Р1, Р2): <div data-tabs>
    //    с панелями <section data-tab="…"> и заголовком <h2> у каждой. Строку
    //    кнопок строит скрипт из заголовков, неоткрытые панели прячет hidden —
    //    их поля остаются в форме и уходят любой кнопкой. Открытая закладка
    //    пишется в скрытое поле tab только при отправке: переключение не меняет
    //    полей, и вопрос раздела 7 без правки не задаётся.
    onEach('[data-tabs]', function (container) {
        var panels = Array.from(container.querySelectorAll(':scope > [data-tab]'));
        if (panels.length < 2) {
            return;
        }
        var list = document.createElement('div');
        list.className = 'tab-list';
        list.setAttribute('role', 'tablist');
        var buttons = panels.map(function (panel) {
            var heading = panel.querySelector(':scope > h2');
            var button = document.createElement('button');
            button.type = 'button';
            button.className = 'tab';
            button.id = panel.id + '-button';
            button.textContent = heading ? heading.textContent.trim() : panel.getAttribute('data-tab');
            button.setAttribute('role', 'tab');
            button.setAttribute('aria-controls', panel.id);
            panel.setAttribute('role', 'tabpanel');
            panel.setAttribute('aria-labelledby', button.id);
            list.appendChild(button);
            return button;
        });
        container.insertAdjacentElement('beforebegin', list);

        function open(index, focus) {
            panels.forEach(function (panel, at) {
                var chosen = at === index;
                panel.hidden = !chosen;
                buttons[at].setAttribute('aria-selected', chosen ? 'true' : 'false');
                buttons[at].tabIndex = chosen ? 0 : -1;
            });
            if (focus) {
                buttons[index].focus();
            }
        }

        function current() {
            return Math.max(0, panels.findIndex(function (panel) {
                return !panel.hidden;
            }));
        }

        var start = panels.findIndex(function (panel) {
            return panel.getAttribute('data-tab') === container.getAttribute('data-tab-open');
        });
        open(Math.max(0, start), false);

        list.addEventListener('click', function (event) {
            var index = buttons.indexOf(event.target.closest('[role=tab]'));
            if (index >= 0) {
                open(index, false);
            }
        });
        list.addEventListener('keydown', function (event) {
            var step = {ArrowRight: 1, ArrowLeft: -1}[event.key];
            var index = event.key === 'Home' ? 0 : event.key === 'End' ? panels.length - 1
                : step ? (current() + step + panels.length) % panels.length : -1;
            if (index >= 0) {
                event.preventDefault();
                open(index, true);
            }
        });

        var form = container.closest('form');
        var field = form && form.querySelector('input[type=hidden][name=tab]');
        if (field) {
            form.addEventListener('submit', function () {
                field.value = panels[current()].getAttribute('data-tab');
            });
        }
    });

    // 9. Набор вложений Реплики (conversation-files, Р4, Р5): поле
    //    <input type=file multiple data-attach-files>, список data-attachments
    //    и строка сообщений data-paste-status рядом с ним. Набор — DataTransfer;
    //    после каждого изменения он присваивается полю, так что форма
    //    отправляет то же поле, что и без скрипта. Выбор кнопкой добавляет
    //    к набору (браузер бы заменил), «×» убирает файл. Без DataTransfer
    //    (старый браузер) поле остаётся обычным.
    var attachments = new WeakMap();

    function attachmentPlace(field, selector) {
        var box = field.closest('fieldset') || field.form || document;
        return box.querySelector(selector);
    }

    function tellAttach(field, text) {
        var status = attachmentPlace(field, '[data-paste-status]');
        if (status) {
            status.textContent = text;
        }
    }

    function showAttachments(field) {
        var state = attachments.get(field);
        field.files = state.set.files;
        var list = attachmentPlace(field, '[data-attachments]');
        if (!list) {
            return;
        }
        list.textContent = '';
        Array.from(state.set.files).forEach(function (file, at) {
            var item = document.createElement('li');
            var name = document.createElement('span');
            name.textContent = file.name;
            var remove = document.createElement('button');
            remove.type = 'button';
            remove.textContent = '×';
            remove.setAttribute('aria-label', 'Убрать «' + file.name + '»');
            remove.addEventListener('click', function () {
                state.set.items.remove(at);
                showAttachments(field);
                tellAttach(field, file.name + ' — убран из файлов запроса.');
            });
            item.appendChild(name);
            item.appendChild(remove);
            list.appendChild(item);
        });
    }

    function addAttachments(field, files) {
        var state = attachments.get(field);
        files.forEach(function (file) {
            state.set.items.add(file);
        });
        showAttachments(field);
    }

    onEach('input[type=file][data-attach-files]', function (field) {
        var set;
        try {
            set = new DataTransfer();
        } catch (ignored) {
            return;
        }
        attachments.set(field, {set: set, pasted: 0});
        // Файлы, выбранные до загрузки скрипта, — тоже в набор.
        addAttachments(field, Array.from(field.files));
        field.addEventListener('change', function () {
            // Присвоение field.files события change не шлёт: здесь — только выбор кнопкой.
            addAttachments(field, Array.from(field.files));
        });
    });

    //    Ctrl+V в любом месте страницы кладёт файлы буфера в набор: картинка —
    //    «Вставка N.<расш.>» (N — номер вставки на странице), скопированный
    //    файл — своим именем. Вставка в редактируемое поле при тексте в буфере
    //    не трогается: Excel и Word кладут рядом с текстом картинку, а вставка
    //    текста в запрос важнее. Вид файла не проверяется: отказ даёт сервер.
    //    Поле ищется в момент вставки: панель могла смениться после загрузки.
    function editable(target) {
        return !!(target && target.closest
            && target.closest('textarea, input, [contenteditable]:not([contenteditable=false])'));
    }

    document.addEventListener('paste', function (event) {
        var field = Array.from(document.querySelectorAll('input[type=file][data-attach-files]'))
            .find(function (input) {
                return attachments.has(input);
            });
        var data = event.clipboardData;
        if (!field || !data) {
            return;
        }
        if (editable(event.target) && Array.from(data.types).indexOf('text/plain') >= 0) {
            return;
        }
        var state = attachments.get(field);
        var files = Array.from(data.items).filter(function (entry) {
            return entry.kind === 'file';
        }).map(function (entry) {
            var blob = entry.getAsFile();
            if (!blob) {
                return null;
            }
            if (entry.type.indexOf('image/') !== 0) {
                return blob;
            }
            state.pasted += 1;
            var subtype = entry.type.split('/')[1];
            var name = 'Вставка ' + state.pasted + '.' + (subtype === 'jpeg' ? 'jpg' : subtype);
            return new File([blob], name, {type: entry.type});
        }).filter(Boolean);
        if (!files.length) {
            return;
        }
        event.preventDefault();
        addAttachments(field, files);
        tellAttach(field, files.map(function (file) {
            return file.name;
        }).join(', ') + ' — в файлах запроса.');
    });

    // 10. Счётчик отмеченного (tablet-search-issue, Р2): <p data-picked="issue">
    //     называет, сколько галочек формы issue отмечено. Галочки лежат вне
    //     формы (атрибут form), поэтому считаются по form.elements. Без
    //     скрипта в абзаце остаётся подсказка «Отметьте Задачи». Он же гасит
    //     кнопки отправки формы, пока ничего не отмечено.
    function countPicked(note) {
        var form = document.getElementById(note.getAttribute('data-picked'));
        if (!form) {
            return;
        }
        var picked = Array.from(form.elements).filter(function (field) {
            return field.type === 'checkbox' && field.checked;
        }).length;
        note.textContent = picked === 0
            ? 'Отметьте Задачи'
            : 'Отмечено: ' + picked;
        // Без отметок выдавать нечего: кнопки формы неактивны, пока ничего
        // не отмечено (issue-without-problems, Р2). Без скрипта они активны,
        // а форма выдачи без Задач не предлагает заполнения.
        form.querySelectorAll('button[type=submit]').forEach(function (button) {
            button.disabled = picked === 0;
        });
    }
    onEach('[data-picked]', countPicked);
    document.addEventListener('change', function (event) {
        var field = event.target;
        if (field.type !== 'checkbox' || !field.form) {
            return;
        }
        document.querySelectorAll('[data-picked="' + field.form.id + '"]').forEach(countPicked);
    });

    // 11. Блоки, помнящие состояние (search-blocks-remember, Р2):
    //     <details data-remember="ключ"> раскрыт или свёрнут так, как его
    //     оставил учитель на этом устройстве, — запомненное главнее правила
    //     сервера и применяется к каждому вставленному Unpoly куску.
    //     Записывается только действие учителя — касание заголовка, — а не
    //     раскрытие сервером: иначе с первого посещения правило сервера
    //     перестало бы действовать. Хранилище может быть недоступно
    //     (закрытое окно, запрет) — тогда блок ведёт себя по правилу сервера.
    var REMEMBER = 'locus.open.';
    function remembered(key) {
        try {
            return window.localStorage.getItem(REMEMBER + key);
        } catch (ignored) {
            return null;
        }
    }
    function remember(key, open) {
        try {
            window.localStorage.setItem(REMEMBER + key, open ? 'open' : 'closed');
        } catch (ignored) {
            // Не запомнилось — следующий показ будет по правилу сервера.
        }
    }
    onEach('details[data-remember]', function (block) {
        var key = block.getAttribute('data-remember');
        var state = remembered(key);
        if (state === 'open' || state === 'closed') {
            block.open = state === 'open';
        }
        var touched = false;
        var summary = block.querySelector(':scope > summary');
        if (summary) {
            summary.addEventListener('click', function () {
                touched = true;
            });
        }
        block.addEventListener('toggle', function () {
            if (touched) {
                touched = false;
                remember(key, block.open);
            }
        });
    });

    // Всё объявленное — к документу при загрузке и к каждому куску,
    // который Unpoly вставил вместо панели (ADR-0066).
    enhance(document);
    if (window.up) {
        document.addEventListener('up:fragment:inserted', function (event) {
            enhance(event.target);
            markRail(event.target);
        });
    }

    // Отметка полосы после подмены основной области (ADR-0068, design.md
    // foreign-object-card, Р5): раздел вычислил сервер — у объекта,
    // открытого из другого раздела, это раздел пришедшего — и записал его
    // в data-section у <main>. Unpoly полосу не размечает (up-nav="false"):
    // по адресу он отметил бы раздел объекта. Кусок без data-section
    // (панель внутри той же страницы) раздела не меняет.
    function markRail(root) {
        var main = root.matches && root.matches('main[data-section]') ? root : null;
        if (!main) {
            return;
        }
        var section = main.getAttribute('data-section');
        document.querySelectorAll('.rail a.raillink[data-section]').forEach(function (link) {
            var current = link.getAttribute('data-section') === section;
            link.classList.toggle('is-active', current);
            if (current) {
                link.setAttribute('aria-current', 'page');
            } else {
                link.removeAttribute('aria-current');
            }
        });
    }
})();

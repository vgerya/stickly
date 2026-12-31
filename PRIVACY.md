# Политика конфиденциальности Stickly

Действует с 31 декабря 2026 года. [English version](#stickly-privacy-policy) · [Українська версія](#політика-конфіденційності-stickly)

Stickly (пакет `com.stickly.app`) — приложение для напоминаний. Разработчик: [vgerya](https://github.com/vgerya). У разработчика нет сервера: ваши напоминания ему не отправляются, и увидеть их он не может. В приложении нет регистрации, рекламы и аналитики.

## Что хранится на телефоне

Напоминания, заметки, фотографии, выбранные мелодии, группы, места и история выполненного лежат в памяти приложения на вашем телефоне. Чтобы напоминания появлялись сразу после перезагрузки, база доступна системе ещё до первой разблокировки.

Если в настройках телефона включено резервное копирование Android, система сохраняет копию данных приложения в вашем аккаунте Google по [правилам Google](https://policies.google.com/privacy). Отключить это можно в настройках телефона. Фотографии и мелодии в облачную копию не входят, они переносятся только напрямую с телефона на телефон.

## Что и когда уходит в интернет

Сам Stickly выходит в сеть только для выбора места на карте. Если вы не открываете карту и поиск мест, он ничего не передаёт. Голосовой ввод и слежение за местом выполняют службы вашего телефона, о них ниже.

| Что | Куда | Когда |
|---|---|---|
| Текст поиска и примерная область поиска | Служба адресов вашего телефона (на большинстве телефонов — Google). Если её нет — [Photon](https://photon.komoot.io), сервис компании komoot | Когда вы вводите адрес или название места |
| Координаты точки под булавкой | Та же служба | Чтобы показать адрес этой точки |
| Видимая область карты и ваш IP-адрес | [OpenFreeMap](https://openfreemap.org), сервер карт | Когда карта готовится к показу или показана |

Названия и тексты напоминаний туда не передаются. Соединение шифруется (HTTPS).

## Геолокация

**«Где я».** Местоположение запрашивается по нажатию и нужно, чтобы показать карту рядом с вами и искать поблизости.

**«Когда приду» и «Когда уйду».** Если вы включили это у напоминания, Stickly использует геолокацию в фоне, даже когда приложение закрыто или не используется. Координаты выбранного места приложение передаёт сервисам Google Play на вашем телефоне. За приходом и уходом следят они, по [правилам Google](https://policies.google.com/privacy), а Stickly получает только сообщение, что вы пришли или ушли. Маршруты и текущие координаты Stickly не записывает и никому не отправляет. Слежение за местом прекращается, когда напоминание повисло, выполнено или удалено.

Без этих функций фоновая геолокация не используется. Разрешение можно не давать или отозвать: напоминания будут появляться в назначенный срок.

## Календарь

Если вы подключили календарь, Stickly читает на телефоне события выбранных календарей: название, время, описание, место и время оповещения. Из ближайших событий он создаёт напоминания. Эти данные остаются на телефоне. Stickly сам ничего не меняет в календаре: по кнопке «Добавить в календарь» открывается готовое событие, и сохраняете его вы. Отключить календарь можно в настройках Stickly.

## Фото, голос и «Поделиться»

- **Фото.** Stickly получает только те снимки, которые вы выбрали, сняли или прислали через «Поделиться», и хранит их уменьшенные копии без данных о месте съёмки. Доступа ко всей галерее у него нет.
- **Голос.** Речь записывает и распознаёт служба вашего телефона (на большинстве телефонов — Google) по своим правилам. Stickly получает только готовый текст.
- **«Поделиться».** Присланный текст или ссылка попадает в новое напоминание и остаётся на телефоне.

## Что видят другие приложения

Название напоминания, заметка, первое фото и название места показываются в уведомлении. Их прочтут приложения, которым вы сами дали доступ к уведомлениям, например программа для часов. Место или ссылка из заметки передаётся картам или браузеру, когда вы на них нажимаете.

## Как удалить данные

Удалите напоминание в приложении, очистите данные Stickly в настройках телефона или удалите приложение. Копией в аккаунте Google управляют настройки резервного копирования.

## Дети

Приложение не предназначено специально для детей и не собирает сведений о возрасте.

## Изменения и вопросы

Новая версия политики появится на этой странице вместе с датой. Вопросы: [github.com/vgerya/stickly/issues](https://github.com/vgerya/stickly/issues). Обсуждение там открытое, не пишите в нём личных данных.

---

# Stickly Privacy Policy

Effective 31 December 2026.

Stickly (package `com.stickly.app`) is a reminders app by [vgerya](https://github.com/vgerya). The developer runs no server: your reminders are never sent to the developer, who cannot see them. There are no accounts, ads or analytics.

**On your phone.** Reminders, notes, photos, chosen sounds, groups, places and history are stored in the app's private storage. To show reminders right after a restart, the database is available to the system before the first unlock. If Android backup is on, the system keeps a copy of the app's data in your Google account under [Google's policy](https://policies.google.com/privacy); you can turn this off in the phone's settings. Photos and sounds are not part of the cloud copy; they move only directly from phone to phone.

**What goes online, and when.** Stickly itself goes online only for choosing a place. If you don't open the map or search for places, it sends nothing. Voice input and watching for a place are done by your phone's services, described below.

| What | Where | When |
|---|---|---|
| Your search text and an approximate search area | Your phone's address service (Google on most phones). If there is none, [Photon](https://photon.komoot.io) by komoot | When you type an address or place name |
| Coordinates of the point under the pin | The same service | To show the address of that point |
| The visible map area and your IP address | [OpenFreeMap](https://openfreemap.org), the map server | When the map is being prepared or shown |

Reminder titles and notes are not sent there. Connections are encrypted (HTTPS).

**Location.** “My location” requests your location when you tap it, to show the map near you and to search nearby.

If you turn on “When I arrive” or “When I leave” for a reminder, Stickly uses location in the background, even when the app is closed or not in use. The app passes the coordinates of the chosen place to Google Play services on your phone. They watch for your arrival or departure under [Google's policy](https://policies.google.com/privacy), and Stickly receives only the message that you have arrived or left. Stickly does not record or send your routes or current coordinates. Watching a place stops once the reminder is pinned, done or deleted.

Without these features background location is not used. You can refuse or revoke the permission; reminders will then appear at their set time.

**Calendar.** If you connect your calendar, Stickly reads events from the calendars you choose, on the phone: title, time, description, location and alert time. It creates reminders from upcoming events. This data stays on the phone. Stickly never changes the calendar itself: “Add to calendar” opens a ready event, and you save it. You can disconnect the calendar in Stickly's settings.

**Photos, voice and sharing.** Stickly receives only the pictures you choose, take or share with it, and keeps reduced copies without the place they were taken. It has no access to your whole gallery. Speech is recorded and recognised by your phone's service (Google on most phones) under its own policy; Stickly receives only the text. Text or links you share with Stickly go into a new reminder and stay on the phone.

**Other apps.** A notification shows the reminder's title, note, first photo and place name. Apps you have given notification access, such as a watch companion, can read them. A place or a link from a note is passed to a maps app or browser when you tap it.

**Deleting data.** Delete a reminder in the app, clear Stickly's data in the phone's settings, or uninstall the app. The copy in your Google account is managed in the phone's backup settings.

**Children.** The app is not directed at children and collects no age information.

**Changes and contact.** A new version of this policy will appear on this page with its date. Questions: [github.com/vgerya/stickly/issues](https://github.com/vgerya/stickly/issues). Issues are public, so please don't post personal data.

---

# Політика конфіденційності Stickly

Діє з 31 грудня 2026 року.

Stickly (пакет `com.stickly.app`) — застосунок для нагадувань. Розробник: [vgerya](https://github.com/vgerya). У розробника немає сервера: ваші нагадування йому не надсилаються, і побачити їх він не може. У застосунку немає реєстрації, реклами й аналітики.

**На телефоні.** Нагадування, нотатки, фотографії, вибрані мелодії, групи, місця та історія лежать у пам’яті застосунку. Щоб нагадування з’являлися одразу після перезавантаження, база доступна системі ще до першого розблокування. Якщо ввімкнено резервне копіювання Android, система зберігає копію даних застосунку у вашому обліковому записі Google за [правилами Google](https://policies.google.com/privacy); вимкнути це можна в налаштуваннях телефона. Фотографії та мелодії до хмарної копії не входять, вони переносяться лише безпосередньо з телефона на телефон.

**Що й коли йде в інтернет.** Сам Stickly виходить у мережу лише для вибору місця. Якщо ви не відкриваєте карту й пошук місць, він нічого не передає. Голосове введення й стеження за місцем виконують служби вашого телефона, про них нижче.

| Що | Куди | Коли |
|---|---|---|
| Текст пошуку й приблизна область пошуку | Служба адрес вашого телефона (на більшості телефонів — Google). Якщо її немає — [Photon](https://photon.komoot.io), сервіс компанії komoot | Коли ви вводите адресу або назву місця |
| Координати точки під шпилькою | Та сама служба | Щоб показати адресу цієї точки |
| Видима область карти та ваша IP-адреса | [OpenFreeMap](https://openfreemap.org), сервер карт | Коли карта готується до показу або показана |

Назви й тексти нагадувань туди не передаються. З’єднання шифрується (HTTPS).

**Геолокація.** «Де я» запитує місцеположення, коли ви натискаєте кнопку, щоб показати карту поруч із вами й шукати поблизу.

Якщо ви ввімкнули в нагадуванні «Коли прийду» або «Коли піду», Stickly використовує геолокацію у фоні, навіть коли застосунок закрито або не використовується. Координати вибраного місця застосунок передає сервісам Google Play на вашому телефоні. За приходом і відходом стежать вони, за [правилами Google](https://policies.google.com/privacy), а Stickly отримує лише повідомлення, що ви прийшли або пішли. Маршрути й поточні координати Stickly не записує й нікому не надсилає. Стеження за місцем припиняється, коли нагадування закріпилося, виконане або видалене.

Без цих функцій фонова геолокація не використовується. Дозвіл можна не давати або відкликати: нагадування з’являтимуться у призначений час.

**Календар.** Якщо ви підключили календар, Stickly читає на телефоні події вибраних календарів: назву, час, опис, місце й час сповіщення. Із найближчих подій він створює нагадування. Ці дані залишаються на телефоні. Stickly сам нічого не змінює в календарі: кнопка «Додати в календар» відкриває готову подію, а зберігаєте її ви. Відключити календар можна в налаштуваннях Stickly.

**Фото, голос і «Поділитися».** Stickly отримує лише ті знімки, які ви вибрали, зняли або надіслали через «Поділитися», і зберігає їхні зменшені копії без даних про місце зйомки. Доступу до всієї галереї він не має. Мовлення записує й розпізнає служба вашого телефона (на більшості телефонів — Google) за власними правилами; Stickly отримує лише готовий текст. Надісланий текст або посилання потрапляє в нове нагадування й залишається на телефоні.

**Інші застосунки.** У сповіщенні видно назву нагадування, нотатку, перше фото й назву місця. Їх прочитають застосунки, яким ви самі дали доступ до сповіщень, наприклад програма для годинника. Місце або посилання з нотатки передається картам або браузеру, коли ви на них натискаєте.

**Видалення даних.** Видаліть нагадування в застосунку, очистьте дані Stickly в налаштуваннях телефона або видаліть застосунок. Копією в обліковому записі Google керують налаштування резервного копіювання.

**Діти.** Застосунок не призначений спеціально для дітей і не збирає відомостей про вік.

**Зміни та запитання.** Нова версія політики з’явиться на цій сторінці разом із датою. Запитання: [github.com/vgerya/stickly/issues](https://github.com/vgerya/stickly/issues). Обговорення там відкрите, не пишіть у ньому особистих даних.

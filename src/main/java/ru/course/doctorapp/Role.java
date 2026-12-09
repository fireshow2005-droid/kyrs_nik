/*
 * ФАЙЛ: Role.java — роли доступа.
 * ЗНАЧЕНИЯ: CLIENT (клиент), DOCTOR (врач), ADMIN (администратор).
 * ЗАЧЕМ: не передавать роль произвольной строкой; parse() читает роль из БД.
 * ПОИСК: [ROLE]
 */

package ru.course.doctorapp;

public enum Role {

    // Клиент: запись, отмена, перенос, отзывы.
    CLIENT("Клиент"),

    // Врач: расписание, приёмы, завершение.
    DOCTOR("Врач"),

    // Администратор: каталог, слоты, модерация.
    ADMIN("Администратор");

    // Русское название для JSON и интерфейса.
    private final String title;

    // Конструктор enum вызывается только для констант выше.
    Role(String title) {
        this.title = title;
    }

    // Возвращает подпись роли для клиента.
    public String title() {
        return title;
    }

    // Строка из БД превращается в enum Role.
    public static Role parse(String value) {

        return Role.valueOf(value.trim().toUpperCase());
    }
}

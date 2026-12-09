package ru.course.doctorapp;

/*
 * FILE: Role.java
 * ROLE: перечисление трёх ролей доступа.
 * USED BY: users.role в БД, Sessions.User, Web.Route.role, Api и DTO.
 * TECHNOLOGIES: Java enum — набор фиксированных констант, безопаснее строк.
 */

/**
 * Роли системы и их русские названия для JSON и интерфейса.
 *
 * <p>Роль хранится в БД строкой, но внутри Java используется enum.
 * Это не даёт случайно передать произвольную строку в проверку доступа.</p>
 */
public enum Role {
    /** Клиент: запись, отмена, перенос, отзывы. */
    CLIENT("Клиент"),

    /** Врач: расписание, приёмы, завершение, статистика. */
    DOCTOR("Врач"),

    /** Администратор: каталог, слоты, модерация, статистика. */
    ADMIN("Администратор");

    /** Русская подпись, которую получает frontend в roleTitle. */
    private final String title;

    /**
     * Конструктор enum. Он всегда приватный: снаружи нельзя создать новую роль.
     *
     * @param title русское название роли
     */
    Role(String title) {
        this.title = title;
    }

    /**
     * @return русское название роли для интерфейса
     */
    public String title() {
        return title;
    }

    /**
     * Превращает строку из БД/JSON в enum.
     *
     * @param value строка CLIENT/DOCTOR/ADMIN в любом регистре
     * @return соответствующая роль
     * @throws IllegalArgumentException если строка не является ролью
     */
    public static Role parse(String value) {
        // trim убирает случайные пробелы, toUpperCase приводит к виду констант.
        return Role.valueOf(value.trim().toUpperCase());
    }
}

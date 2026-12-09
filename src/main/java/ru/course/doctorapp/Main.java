package ru.course.doctorapp;

/*
 * FILE: Main.java
 * ROLE: самая первая точка входа в приложение.
 * CHAIN: JVM -> Main.main -> new App(...) -> App.start() -> JDK HttpServer.
 * TECHNOLOGIES: System.getenv (переменные окружения), Runtime shutdown hook,
 *               обычный jar-запуск без внешнего контейнера.
 */

/**
 * Запуск: java -jar doctor-appointment-1.0.0.jar
 * Порт: 8080 или переменная окружения PORT.
 * База: data/app.db или переменная окружения APP_DB.
 *
 * <p>Класс намеренно не содержит бизнес-логики: он только читает настройки,
 * создаёт App и передаёт управление серверу. Это позволяет тестам создать App
 * отдельно, на случайном порту и с временной базой.</p>
 */
public final class Main {

    /**
     * Приватный конструктор запрещает случайное создание Main:
     * класс используется только через статический main.
     */
    private Main() {
    }

    /**
     * Читает настройки, создаёт и запускает приложение.
     *
     * @param args аргументы командной строки не используются:
     *             настройки передаются через PORT и APP_DB
     */
    public static void main(String[] args) {
        // PORT позволяет запустить несколько копий или обойти занятый 8080.
        // getOrDefault не бросает исключение, если переменная не задана.
        int port = Integer.parseInt(System.getenv().getOrDefault("PORT", "8080"));

        // APP_DB отделяет рабочую базу от тестовой/временной.
        String dbPath = System.getenv().getOrDefault("APP_DB", "data/app.db");

        // App создаёт БД, Seeder, сервисы, Api, Sessions и HttpServer.
        // start() начинает принимать HTTP-запросы.
        App app = new App(dbPath, port).start();

        // Ctrl+C завершает JVM; hook корректно останавливает HttpServer и закрывает SQLite.
        Runtime.getRuntime().addShutdownHook(new Thread(app::close));

        // Эти строки помогают быстро узнать фактический порт (важно при port=0 в тестах).
        System.out.println("MedZapis started: http://localhost:" + app.port());
        System.out.println("Database: " + dbPath);
    }
}

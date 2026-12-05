package ru.course.doctorapp;

/**
 * Запуск: java -jar doctor-appointment-1.0.0.jar
 * Порт: 8080 или переменная окружения PORT.
 * База: data/app.db или переменная окружения APP_DB.
 */
public final class Main {

    private Main() {
    }

    public static void main(String[] args) {
        // Настройки можно переопределить переменными окружения — удобно для тестов и другого порта.
        int port = Integer.parseInt(System.getenv().getOrDefault("PORT", "8080"));
        String dbPath = System.getenv().getOrDefault("APP_DB", "data/app.db");

        App app = new App(dbPath, port).start();
        // При Ctrl+C корректно останавливаем сервер и закрываем SQLite.
        Runtime.getRuntime().addShutdownHook(new Thread(app::close));
        System.out.println("MedZapis started: http://localhost:" + app.port());
        System.out.println("Database: " + dbPath);
    }
}

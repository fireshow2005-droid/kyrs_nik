/*
 * ФАЙЛ: Main.java — точка входа приложения.
 * ЧТО ДЕЛАЕТ: читает PORT и APP_DB, создаёт App, запускает HTTP-сервер
 * и регистрирует shutdown hook для корректной остановки.
 * ПОИСК: [MAIN]
 */

package ru.course.doctorapp;

public final class Main {

    private Main() {
    }

    public static void main(String[] args) {

        // Порт можно переопределить через PORT; по умолчанию 8080.
        int port = Integer.parseInt(System.getenv().getOrDefault("PORT", "8080"));

        // Путь к SQLite можно переопределить через APP_DB.
        String dbPath = System.getenv().getOrDefault("APP_DB", "data/app.db");

        // Создаём приложение и сразу запускаем HTTP-сервер.
        App app = new App(dbPath, port).start();

        // При Ctrl+C закрываем сервер и соединение с БД.
        Runtime.getRuntime().addShutdownHook(new Thread(app::close));

        System.out.println("MedZapis started: http://localhost:" + app.port());
        System.out.println("Database: " + dbPath);
    }
}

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

        int port = Integer.parseInt(System.getenv().getOrDefault("PORT", "8080"));

        String dbPath = System.getenv().getOrDefault("APP_DB", "data/app.db");

        App app = new App(dbPath, port).start();

        Runtime.getRuntime().addShutdownHook(new Thread(app::close));

        System.out.println("MedZapis started: http://localhost:" + app.port());
        System.out.println("Database: " + dbPath);
    }
}

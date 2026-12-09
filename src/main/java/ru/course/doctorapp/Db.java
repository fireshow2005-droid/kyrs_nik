/*
 * ФАЙЛ: Db.java — тонкая обёртка над JDBC и SQLite.
 * ЧТО ДЕЛАЕТ: открывает соединение, выполняет schema.sql, даёт query/update/insert
 * и транзакцию. Все методы synchronized, потому что соединение одно.
 * ПОИСК: [DB] запрос | транзакция | схема
 */

package ru.course.doctorapp;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.List;

public final class Db implements AutoCloseable {

    // Превращает строку ResultSet в объект.
    @FunctionalInterface
    public interface RowMapper<T> {
        T map(ResultSet resultSet) throws SQLException;
    }

    // Работа, которую выполняет транзакция.
    @FunctionalInterface
    public interface Work<T> {
        T run() throws Exception;
    }

    // Одно соединение SQLite на всё приложение.
    private final Connection connection;

    // Открывает БД и создаёт схему при старте.
    public Db(String path) {
        try {
            Path file = Path.of(path).toAbsolutePath();
            if (file.getParent() != null) {
                Files.createDirectories(file.getParent());
            }
            connection = DriverManager.getConnection("jdbc:sqlite:" + file);
            connection.setAutoCommit(true);
            exec("PRAGMA foreign_keys = ON");
            createSchema();
        } catch (Exception exception) {
            throw new IllegalStateException("Не удалось открыть базу " + path, exception);
        }
    }

    // [DB] SELECT-запросы и RowMapper
    public synchronized <T> List<T> query(String sql, RowMapper<T> mapper, Object... parameters) {

        try (PreparedStatement statement = connection.prepareStatement(sql)) {
            bind(statement, parameters);

            try (ResultSet resultSet = statement.executeQuery()) {
                List<T> rows = new ArrayList<>();
                while (resultSet.next()) {

                    rows.add(mapper.map(resultSet));
                }
                return rows;
            }
        } catch (SQLException exception) {

            throw new IllegalStateException("Ошибка SQL: " + sql, exception);
        }
    }

    // SELECT одной строки или null.
    public synchronized <T> T queryOne(String sql, RowMapper<T> mapper, Object... parameters) {
        List<T> rows = query(sql, mapper, parameters);
        return rows.isEmpty() ? null : rows.get(0);
    }

    // INSERT/UPDATE/DELETE без возврата id.
    public synchronized int update(String sql, Object... parameters) {
        try (PreparedStatement statement = connection.prepareStatement(sql)) {
            bind(statement, parameters);

            return statement.executeUpdate();
        } catch (SQLException exception) {
            throw new IllegalStateException("Ошибка SQL: " + sql, exception);
        }
    }

    // INSERT с возвратом сгенерированного id.
    public synchronized long insert(String sql, Object... parameters) {

        try (PreparedStatement statement = connection.prepareStatement(sql, Statement.RETURN_GENERATED_KEYS)) {
            bind(statement, parameters);
            statement.executeUpdate();
            try (ResultSet keys = statement.getGeneratedKeys()) {
                if (keys.next()) {
                    return keys.getLong(1);
                }
            }

            try (Statement last = connection.createStatement();
                 ResultSet row = last.executeQuery("SELECT last_insert_rowid()")) {
                if (row.next()) {
                    return row.getLong(1);
                }
            }
            throw new IllegalStateException("Не удалось получить id вставленной строки");
        } catch (SQLException exception) {
            throw new IllegalStateException("Ошибка SQL: " + sql, exception);
        }
    }

    // [DB] транзакция: commit или rollback
    public synchronized <T> T transaction(Work<T> work) {
        try {

            connection.setAutoCommit(false);
            T result = work.run();

            connection.commit();
            return result;
        } catch (RuntimeException exception) {

            rollbackQuietly();
            throw exception;
        } catch (Exception exception) {

            rollbackQuietly();
            throw new IllegalStateException("Ошибка транзакции", exception);
        } finally {
            try {

                connection.setAutoCommit(true);
            } catch (SQLException ignored) {

            }
        }
    }

    // COUNT(*) с защитой от null.
    public synchronized long count(String sql, Object... parameters) {
        Long value = queryOne(sql, resultSet -> resultSet.getLong(1), parameters);
        return value == null ? 0 : value;
    }

    // AVG(...) с защитой от null.
    public synchronized double average(String sql, Object... parameters) {
        Double value = queryOne(sql, resultSet -> resultSet.getDouble(1), parameters);
        return value == null ? 0 : value;
    }

    // Выполняет SQL без параметров: PRAGMA/DDL.
    public synchronized void exec(String sql) {
        try (Statement statement = connection.createStatement()) {
            statement.execute(sql);
        } catch (SQLException exception) {
            throw new IllegalStateException("Ошибка SQL: " + sql, exception);
        }
    }

    // [DB] создание схемы из schema.sql
    private void createSchema() throws IOException, SQLException {

        String schema;
        try (InputStream stream = Db.class.getResourceAsStream("/schema.sql")) {
            if (stream == null) {
                throw new IllegalStateException("schema.sql не найден в classpath");
            }
            schema = new String(stream.readAllBytes(), StandardCharsets.UTF_8);
        }

        StringBuilder clean = new StringBuilder();
        for (String line : schema.split("\\R")) {
            String trimmed = line.trim();
            if (!trimmed.isEmpty() && !trimmed.startsWith("--")) {
                clean.append(line).append('\n');
            }
        }

        for (String statementText : clean.toString().split(";")) {
            String sql = statementText.trim();
            if (!sql.isEmpty()) {
                exec(sql);
            }
        }
    }

    // Подставляет parameters в ? по порядку.
    private void bind(PreparedStatement statement, Object... parameters) throws SQLException {
        for (int index = 0; index < parameters.length; index += 1) {
            statement.setObject(index + 1, parameters[index]);
        }
    }

    // Откат, не скрывающий исходную ошибку.
    private void rollbackQuietly() {
        try {
            connection.rollback();
        } catch (SQLException ignored) {

        }
    }

    // Закрывает соединение при остановке.
    @Override
    public synchronized void close() {
        try {
            connection.close();
        } catch (SQLException ignored) {

        }
    }
}

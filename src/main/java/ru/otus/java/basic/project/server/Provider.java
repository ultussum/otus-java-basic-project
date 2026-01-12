package ru.otus.java.basic.project.server;

import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.sql.*;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;

public class Provider {
    private Connection connection;
    public static final Logger logger = LogManager.getLogger(Provider.class.getName());
    private static final String DB_URL = "jdbc:postgresql://localhost:5432/otus-project-db";
    private static final String DB_USER = "postgres";
    private static final String DB_PAS = "postgres";

    public Provider() {
        connectDataBase();
    }

    public void connectDataBase() {
        try {
            connection = DriverManager.getConnection(DB_URL, DB_USER, DB_PAS);
            logger.info("Подключение к БД установлено");
        } catch (SQLException e) {
            logger.error("Ошибка подключения к БД: " + e.getMessage());
        }
    }
    public String readSql(String filename) {
        try (InputStream input = getClass().getClassLoader()
                .getResourceAsStream("querys/" + filename)) {
            if (input == null) {
                System.err.println("SQL‑файл не найден: " + filename);
                return null;
            }
            return new String(input.readAllBytes(), StandardCharsets.UTF_8);
        } catch (IOException e) {
            System.err.println("Ошибка чтения файла " + filename + ": " + e.getMessage());
            return null;
        }
    }

    public HashMap<String, List<String>> searchUser(String login, String password) {
        HashMap<String, List<String>> user = new HashMap<>();
        try (PreparedStatement ps = connection.prepareStatement(readSql("SEARCH_USER_QUERY"))) {
            ps.setString(1, login);
            ps.setString(2, password);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    String username = rs.getString("username");
                    String role = rs.getString("name_role");
                    if (!user.containsKey(username)) {
                        user.put(username, new ArrayList<>());
                    }
                    user.get(username).add(role);
                }
                try (PreparedStatement ups = connection.prepareStatement(readSql("UPDATE_STATE_ENTRY"))) {
                    ups.setString(1, "Active");
                    ups.setTimestamp(2, Timestamp.valueOf(LocalDateTime.now()));
                    ups.setString(3, "");
                    ups.setString(4, login);
                    ups.executeUpdate();
                }
            }
        } catch (SQLException e) {
            logger.error("Ошибка поиска пользователя с логином {}: {}", login, e.getMessage(), e);
        }
        return user;
    }

    public boolean checkUniqueLogin(String login) {
        try (PreparedStatement ps = connection.prepareStatement(readSql("CHECK_LOGIN_QUERY"))) {
            ps.setString(1, login);
            try (ResultSet rs = ps.executeQuery()) {
                if (rs.next()) {
                    return true;
                }
                return false;
            }
        } catch (SQLException e) {
            logger.error("Ошибка проверки логина {}: {}", login, e.getMessage(), e);
            return false;
        }
    }

    public boolean checkUniqueUsername(String username) {
        try (PreparedStatement ps = connection.prepareStatement(readSql("CHECK_USERNAME_QUERY"))) {
            ps.setString(1, username);
            try (ResultSet rs = ps.executeQuery()) {
                if (rs.next()) {
                    return true;
                }
                return false;
            }
        } catch (SQLException e) {
            logger.error("Ошибка проверки имени {}: {}", username, e.getMessage(), e);
            return false;
        }
    }

    public HashMap<String, List<String>> createUser(String login, String password, String username) {
        HashMap<String, List<String>> user = new HashMap<>();
        try (PreparedStatement ps = connection.prepareStatement(readSql("USER_INSERT"), Statement.RETURN_GENERATED_KEYS)) {
            ps.setString(1, username);
            ps.setString(2, login);
            ps.setString(3, password);
            ps.setString(4, "Active");
            ps.setTimestamp(5, Timestamp.valueOf(LocalDateTime.now()));
            ps.executeUpdate();
            try (ResultSet rs = ps.getGeneratedKeys()) {
                if (rs.next()) {
                    int userId = rs.getInt("id");
                    try (PreparedStatement psRole = connection.prepareStatement(readSql("USER_ROLE_INSERT"))) {
                        psRole.setInt(1, userId);
                        psRole.executeUpdate();
                    }
                }
            }
            user.put(username, new ArrayList<>(List.of("user")));
        } catch (SQLException e) {
            logger.error("Ошибка создания пользователя: " + e.getMessage());
        }
        return user;
    }

    public void inactiveUser(String username) {
        try (PreparedStatement ps = connection.prepareStatement(readSql("UPDATE_STATE_ENTRY"))) {
            ps.setString(1, "Inactive");
            ps.setTimestamp(2, Timestamp.valueOf(LocalDateTime.now()));
            ps.setString(3, username);
            ps.setString(4, "");
            ps.executeUpdate();
        } catch (SQLException e) {
            logger.error("Ошибка обновления пользователя {}: {}", username, e.getMessage(), e);
        }
    }

    public List<String> listActiveClient() {
        List<String> activeClient = new ArrayList<>();
        try (PreparedStatement ps = connection.prepareStatement(readSql("ACTIVE_USER"))) {
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    String username = rs.getString("username");
                    activeClient.add(username);
                }
            }
        } catch (SQLException e) {
            logger.error("Ошибка вывода активных пользователей: " + e.getMessage());
        }
        return activeClient;
    }

    public String lastActiveClient(String username) {
        try (PreparedStatement ps = connection.prepareStatement(readSql("LAST_ACTIVE_USER"))) {
            ps.setString(1, username);
            try (ResultSet rs = ps.executeQuery()) {
                if (rs.next()) {
                    LocalDateTime lastTime = rs.getTimestamp("last_active").toLocalDateTime();
                    String state = rs.getString("current_state");
                    return state + lastTime.format(DateTimeFormatter.ofPattern(" dd.MM.yyyy HH:mm"));
                }
            }
        } catch (SQLException e) {
            logger.error("Ошибка вывода последнего времени активности пользователя {}: {}", username, e.getMessage(), e);
        }
        return null;
    }

    public boolean changeName(String oldName, String newName) {
        try (PreparedStatement ps = connection.prepareStatement(readSql("UPDATE_USERNAME"))) {
            ps.setString(1, newName);
            ps.setString(2, oldName);
            ps.executeUpdate();
            return true;
        } catch (SQLException e) {
            logger.error("Ошибка смены имени пользователя {}: {}", oldName, e.getMessage(), e);
        }
        return false;
    }

    public List<String> addListRoom() {
        try (PreparedStatement ps = connection.prepareStatement(readSql("ALL_ROOMS"))) {
            List<String> rooms = new ArrayList<>();
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    String nameRoom = rs.getString("name_room");
                    rooms.add(nameRoom);
                }
                return rooms;
            }
        } catch (SQLException e) {
            logger.error("Ошибка вывода комнат: " + e.getMessage(), e);
        }
        return null;
    }

    public boolean checkQuantityRoom(String ownerName) {
        try (PreparedStatement ps = connection.prepareStatement(readSql("CHECK_COUNT_ROOMS_BY_OWNER"))) {
            ps.setString(1, ownerName);
            try (ResultSet rs = ps.executeQuery()) {
                if (rs.next()) {
                    return rs.getInt("room_count") >= 5;
                }
                return false;
            }
        } catch (SQLException e) {
            logger.error("Ошибка проверки количества комнат у пользователя {}: {}", ownerName, e.getMessage(), e);
            return false;
        }
    }

    public boolean checkUniqueRoom(String nameRoom) {
        try (PreparedStatement ps = connection.prepareStatement(readSql("CHECK_NAME_ROOM"))) {
            ps.setString(1, nameRoom);
            try (ResultSet rs = ps.executeQuery()) {
                if (rs.next()) {
                    return true;
                }
                return false;
            }
        } catch (SQLException e) {
            logger.error("Ошибка проверки логина {}: {}", nameRoom, e.getMessage(), e);
            return false;
        }
    }

    public boolean createRoom(String nameRoom, String password, String owner) {
        try (PreparedStatement ps = connection.prepareStatement(readSql("ROOM_INSERT, Statement.RETURN_GENERATED_KEYS"))) {
            ps.setString(1, nameRoom);
            ps.setString(2, password);
            ps.setTimestamp(3, Timestamp.valueOf(LocalDateTime.now()));
            ps.setString(4, owner);
            ps.executeUpdate();
            return true;
        } catch (SQLException e) {
            logger.error("Ошибка создания комнаты: " + e.getMessage());
        }
        return false;
    }

    public void addMessageRoom(String username, String nameRoom, String message) {
        try (PreparedStatement ps = connection.prepareStatement(readSql("MESSAGE_ROOM_INSERT, Statement.RETURN_GENERATED_KEYS"))) {
            ps.setString(1, username);
            ps.setString(2, nameRoom);
            ps.setString(3, message);
            ps.setTimestamp(4, Timestamp.valueOf(LocalDateTime.now()));
            ps.executeUpdate();
        } catch (SQLException e) {
            logger.error("Ошибка добавления сообщения в БД: " + e.getMessage());
        }
    }

    public boolean searchRoom(String nameRoom, String passRoom) {
        try (PreparedStatement ps = connection.prepareStatement(readSql("SEARCH_ROOM"))) {
            ps.setString(1, nameRoom);
            ps.setString(2, passRoom);
            try (ResultSet rs = ps.executeQuery()) {
                if (rs.next()) {
                    return true;
                }
                return false;
            }
        } catch (SQLException e) {
            logger.error("Ошибка поиска комнаты {}: {}", nameRoom, e.getMessage(), e);
            return false;
        }
    }

    public List<String> historyMessage(String nameRoom) {
        List<String> messages = new ArrayList<>();
        try (PreparedStatement ps = connection.prepareStatement(readSql("HISTORY_MESSAGE_ROOM"))) {
            ps.setString(1, nameRoom);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    String username = rs.getString("username");
                    String content = rs.getString("content");
                    LocalDateTime sendTime = rs.getTimestamp("time_send").toLocalDateTime();
                    messages.add(username + sendTime.format(DateTimeFormatter.ofPattern(" dd.MM.yyyy HH:mm")) + " " + content);
                }
            }
        } catch (SQLException e) {
            logger.error("Ошибка вывода сообщений: " + e.getMessage());
        }
        return messages;
    }

    public boolean checkOwnerRoom(String userName, String nameRoom) {
        try (PreparedStatement ps = connection.prepareStatement(readSql("CHECK_OWNER_ROOM"))) {
            ps.setString(1, nameRoom);
            ps.setString(2, userName);
            try (ResultSet rs = ps.executeQuery()) {
                if (rs.next()) {
                    return true;
                }
                return false;
            }
        } catch (SQLException e) {
            logger.error("Ошибка проверки владельца комнаты {}: {}", nameRoom, e.getMessage(), e);
            return false;
        }
    }

    public void updateLastEntryRoom(String nameRoom) {
        try (PreparedStatement ps = connection.prepareStatement(readSql("UPDATE_LAST_ENTRY_ROOM"))) {
            ps.setTimestamp(1, Timestamp.valueOf(LocalDateTime.now()));
            ps.setString(2, nameRoom);
            ps.executeUpdate();
        } catch (SQLException e) {
            logger.error("Ошибка обновления времени входа в комнату {}: {}", nameRoom, e.getMessage(), e);
        }
    }

    public void delRoom(String nameRoom) {
        try (PreparedStatement ps = connection.prepareStatement(readSql("DELETE_ROOM"))) {
            ps.setString(1, nameRoom);
            ps.executeUpdate();
        } catch (SQLException e) {
            logger.error("Ошибка удаления комнаты {}: {}", nameRoom, e.getMessage(), e);
        }
    }

    public void cleanupExpiredRooms() {
        try (PreparedStatement ps = connection.prepareStatement(readSql("CLEAN_ROOM"))) {
            ps.executeUpdate();
        } catch (SQLException e) {
            logger.error("Ошибка при очистке комнат: {}", e.getMessage());
        }
    }
}

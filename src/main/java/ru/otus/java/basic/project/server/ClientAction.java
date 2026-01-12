package ru.otus.java.basic.project.server;

import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

import java.io.*;
import java.net.*;

import java.util.*;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicLong;

public class ClientAction {
    public static final Logger logger = LogManager.getLogger(ClientAction.class.getName());
    private Socket socket;
    private Server server;
    private DataInputStream in;
    private DataOutputStream out;
    private String username;
    private volatile boolean authenticated;
    private volatile boolean isDisconnecting = false;
    private List<String> roles;
    private String currentRoom;

    public ClientAction(Socket socket, Server server) throws IOException {
        this.socket = socket;
        this.server = server;
        this.in = new DataInputStream(socket.getInputStream());
        this.out = new DataOutputStream(socket.getOutputStream());
        this.roles = new ArrayList<>();

        new Thread(() -> {
            try {
                AtomicLong lastActivity = new AtomicLong(System.currentTimeMillis());
                ScheduledExecutorService timeoutChecker = Executors.newSingleThreadScheduledExecutor();
                timeoutChecker.scheduleAtFixedRate(() -> {
                    try {
                        if (Thread.interrupted()) {
                            timeoutChecker.shutdown();
                            return;
                        }
                        if (socket.isClosed()) {
                            timeoutChecker.shutdown();
                            return;
                        }
                        long currentTime = System.currentTimeMillis();
                        long lastActive = lastActivity.get();
                        if (currentTime - lastActive > Constant.INACTIVITY_TIMEOUT) {
                            logger.info("Пользователь {} отключён по таймауту бездействия", username);
                            isDisconnecting = true;
                            sendMsg("/timeout - Вы отключены из‑за бездействия (более 20 минут)");
                            authenticated = false;
                            timeoutChecker.shutdown();
                            disconnect();
                            return;
                        }
                    } catch (Exception e) {
                        logger.error("Ошибка в таймере бездействия: " + e.getMessage());
                        isDisconnecting = true;
                        timeoutChecker.shutdown();
                    }
                }, Constant.CHECK_INTERVAL, Constant.CHECK_INTERVAL, TimeUnit.MILLISECONDS);

                while (!authenticated && !isDisconnecting) {
                    sendMsg("Перед работой с чатом необходимо выполнить аутентификацию '/auth login password'" +
                            " или регистрацию '/register login password username'");
                    String message = in.readUTF();
                    if (message.startsWith("/")) {
                        if (message.startsWith(Constant.COMMAND_EXIT)) {
                            sendMsg("/exitok - Вы успешно отключились");
                            break;
                        }
                        if (message.startsWith(Constant.COMMAND_AUTH)) {
                            String[] token = message.split(" ");
                            if (token.length != 3) {
                                sendMsg(Constant.MESSAGE_INVALID_COMMAND + Constant.COMMAND_AUTH);
                                continue;
                            }
                            if (server.getAuthenticatedProvider()
                                    .authenticate(this, token[1], token[2])) {
                                authenticated = true;
                                break;
                            }
                            continue;
                        }
                        if (message.startsWith(Constant.COMMAND_REG)) {
                            String[] token = message.split(" ");
                            if (token.length != 4) {
                                sendMsg(Constant.MESSAGE_INVALID_COMMAND + Constant.COMMAND_REG);
                                continue;
                            }
                            if (server.getAuthenticatedProvider()
                                    .register(this, token[1], token[2], token[3])) {
                                authenticated = true;
                                break;
                            }
                        }
                    }
                }
                while (authenticated && !isDisconnecting) {
                    String message;
                    try {
                        message = in.readUTF();
                        lastActivity.set(System.currentTimeMillis());
                        if (message.startsWith("/")) {
                            String command = message.split(" ")[0].toLowerCase();

                            switch (command) {
                                case Constant.COMMAND_EXIT -> {
                                    sendMsg("/exitok - Вы успешно отключились");
                                    break;
                                }
                                case Constant.COMMAND_PRIVATE_MESSAGE -> {
                                    String[] token = message.split(" ", 3);
                                    if (token.length != 3) {
                                        sendMsg(Constant.MESSAGE_INVALID_COMMAND + Constant.COMMAND_PRIVATE_MESSAGE);
                                        continue;
                                    }
                                    String toUser = token[1];
                                    message = token[2];
                                    server.privateMessage(message, toUser, username);
                                }
                                case Constant.COMMAND_BLOCK -> {
                                    if (!roles.contains(Constant.ADMIN_ROLE)) {
                                        sendMsg("У вас нет прав на отключение пользователей");
                                        continue;
                                    }
                                    String[] token = message.split(" ");
                                    if (token.length < 2) {
                                        sendMsg(Constant.MESSAGE_INVALID_COMMAND + Constant.COMMAND_BLOCK);
                                        continue;
                                    }
                                    String targetUser = token[1];
                                    if (server.banClient(targetUser, username)) {
                                        sendMsg("Пользователь " + targetUser + " отключен");
                                    } else {
                                        sendMsg("Пользователь не найден");
                                    }
                                }
                                case Constant.COMMAND_ACTIVE_USER -> server.listActiveClient(this);
                                case Constant.COMMAND_CHANGE_NAME -> {
                                    String[] token = message.split(" ");
                                    if (token.length != 2) {
                                        sendMsg(Constant.MESSAGE_INVALID_COMMAND + Constant.COMMAND_CHANGE_NAME);
                                        continue;
                                    }
                                    String newUsername = token[1];
                                    if (server.changeUsername(this, newUsername)) {
                                        sendMsg("Имя успешно изменено на " + newUsername);
                                    } else {
                                        sendMsg("Не удалось изменить имя");
                                    }
                                }
                                case Constant.COMMAND_LAST_ACTIVITY -> {
                                    String[] token = message.split(" ");
                                    if (token.length != 2) {
                                        sendMsg(Constant.MESSAGE_INVALID_COMMAND + Constant.COMMAND_LAST_ACTIVITY);
                                        continue;
                                    }
                                    String nameUser = token[1];
                                    sendMsg(server.lastActiveClient(nameUser));
                                }
                                case Constant.COMMAND_SHUTDOWN -> {
                                    if (!roles.contains(Constant.ADMIN_ROLE)) {
                                        sendMsg("У вас нет прав на остановку сервера");
                                        continue;
                                    }
                                    server.requestShutdown(username);
                                    isDisconnecting = true;
                                    break;
                                }
                                case Constant.COMMAND_CREATE_ROOM -> {
                                    String[] token = message.split(" ");
                                    String nameRoom = token[1];
                                    String passRoom = null;
                                    if (token.length == 3) {
                                        passRoom = token[2];
                                    }
                                    server.createRoom(nameRoom, passRoom, this);
                                }
                                case Constant.COMMAND_AVAILABLE_ROOMS -> server.listAvailableRoom(this);
                                case Constant.COMMAND_ENTER_ROOM -> {
                                    String[] token = message.split(" ");
                                    String nameRoom = token[1];
                                    String passRoom = null;
                                    if (token.length == 3) {
                                        passRoom = token[2];
                                    }
                                    server.enterRoom(nameRoom, passRoom, this);
                                }
                                case Constant.COMMAND_LEAVE_ROOM -> {
                                    server.connectClient(this, Constant.DEFAULT_ROOM);
                                    sendMsg("Вы перешли в общую комнату");
                                }
                                case Constant.COMMAND_EXPEL_ROOM -> {
                                    String[] token = message.split(" ");
                                    String nameUser = token[1];
                                    server.expelClientRoom(this, nameUser);
                                }
                                case Constant.COMMAND_DELETE_ROOM -> {
                                    String[] token = message.split(" ");
                                    String nameRoom = token[1];
                                    server.deleteRoom(this, nameRoom);
                                }
                                default -> sendMsg("Неизвестная команда");
                            }
                        } else {
                            server.broadcastMessage(username, message, currentRoom);
                        }
                    } catch (EOFException | SocketException e) {
                        logger.info("Клиент отключился: " + e.getMessage());
                        break;
                    } catch (IOException e) {
                        logger.error("Ошибка при чтении сообщения: " + e.getMessage());
                        break;
                    }
                }
            } catch (IOException e) {
                throw new RuntimeException(e);
            } finally {
                disconnect();
            }
        }).start();
    }

    public void sendMsg(String message) {
        try {
            out.writeUTF(message);
        } catch (IOException e) {
            throw new RuntimeException(e);
        }
    }

    public String getUsername() {
        return username;
    }

    public void setUsername(String username) {
        this.username = username;
    }

    public List<String> getRoles() {
        return roles;
    }

    public void setRoles(List<String> roles) {
        this.roles = roles;
    }

    public String getCurrentRoom() {
        return currentRoom;
    }

    public void setCurrentRoom(String currentRoom) {
        this.currentRoom = currentRoom;
    }

    public void disconnect() {
        server.disconnectClient(this);
        try {
            if (in != null) {
                in.close();
            }
        } catch (IOException e) {
            throw new RuntimeException(e);
        }
        try {
            if (out != null) {
                out.close();
            }
        } catch (IOException e) {
            throw new RuntimeException(e);
        }
        try {
            if (socket != null) {
                socket.close();
            }
        } catch (IOException e) {
            throw new RuntimeException(e);
        }
    }
}

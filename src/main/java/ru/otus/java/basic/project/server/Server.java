package ru.otus.java.basic.project.server;

import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

import java.io.IOException;
import java.net.ServerSocket;
import java.net.Socket;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;

public class Server {
    public static final Logger logger = LogManager.getLogger(Server.class.getName());
    public ScheduledExecutorService scheduler = Executors.newSingleThreadScheduledExecutor();
    private int port;
    private RoomManager roomManager;
    private AuthenticatedProvider authenticatedProvider;
    private Provider provider;

    public Server(int port) {
        this.port = port;
        this.provider = new Provider();
        this.roomManager = new RoomManager(provider.addListRoom());
        authenticatedProvider = new InMemoryAuthenticatedProvider(this, this.provider);
    }

    public void start() {
        try (ServerSocket serverSocket = new ServerSocket(port)) {
            logger.info("Сервер запущен");
            scheduler.scheduleAtFixedRate(
                    provider::cleanupExpiredRooms,
                    3600,
                    24 * 60 * 60,
                    TimeUnit.SECONDS
            );
            while (!serverSocket.isClosed()) {
                Socket socket = serverSocket.accept();
                new ClientAction(socket, this);
            }
        } catch (IOException e) {
            logger.error("Сервер не поднялся!");
        }
    }

    public synchronized void requestShutdown(String initiator) {
        logger.info("Получен запрос на остановку сервера от пользователя {}", initiator);
        for (ClientAction c : roomManager.allClient()) {
            c.sendMsg("Сервер будет остановлен через 30 секунд.");
        }
        CompletableFuture.runAsync(() -> {
            try {
                Thread.sleep(30_000);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
            forceShutdown();
        });
    }

    private void forceShutdown() {
        logger.info("Начинается принудительная остановка сервера...");
        roomManager.allClient().forEach(client -> {
            try {
                client.sendMsg("Сервер остановлен. До свидания!");
                client.disconnect();
            } catch (Exception e) {
                logger.debug("Ошибка при отключении клиента {}: {}", client.getUsername(), e.getMessage());
            }
        });
        if (scheduler != null) scheduler.shutdown();
        logger.info("Сервер остановлен");
        System.exit(0);
    }

    public void connectClient(ClientAction clientAction, String nameRoom) {
        if (!roomManager.addConnectionRoom(clientAction, nameRoom)) {
            logger.info("Не удалось подключить пользователя {} к комнате {}", clientAction.getUsername(), nameRoom);
            return;
        }
        String currentRoom = clientAction.getCurrentRoom();
        if (currentRoom != null && !currentRoom.isEmpty() && !currentRoom.equals(Constant.DEFAULT_ROOM)) {
            for (ClientAction c : roomManager.activeClientRoom(currentRoom)) {
                c.sendMsg(clientAction.getUsername() + " отключился от чата");
            }
        }
        clientAction.setCurrentRoom(nameRoom);
        logger.info("Пользователь {} успешно подключился к комнате {}", clientAction.getUsername(), nameRoom);
    }

    public void disconnectClient(ClientAction clientAction) {
        provider.inactiveUser(clientAction.getUsername());
        logger.info("Пользователь {} отключился", clientAction.getUsername());
        roomManager.delConnectionRoom(clientAction);
    }

    public boolean isUsernameBusy(String username) {
        if (roomManager.searchUser(username) != null) {
            return true;
        }
        return false;
    }

    public void broadcastMessage(String username, String message, String currentRoom) {
        String timeSend = String.valueOf(LocalTime.now().format(DateTimeFormatter.ofPattern("HH:mm")));
        for (ClientAction c : roomManager.activeClientRoom(currentRoom)) {
            c.sendMsg(username + " (" + timeSend + "): " + message);
        }
        if (!currentRoom.equals(Constant.DEFAULT_ROOM)) {
            provider.addMessageRoom(username, currentRoom, message);
        }
    }

    public void privateMessage(String message, String toUser, String fromUser) {
        String timeSend = String.valueOf(LocalTime.now().format(DateTimeFormatter.ofPattern("HH:mm")));
        roomManager.searchUser(toUser).sendMsg(fromUser + "(личное)(" + timeSend + "): " + message);
    }

    public boolean banClient(String targetUsername, String adminUsername) {
        ClientAction client = roomManager.searchUser(targetUsername);
        if (client == null) {
            logger.warn("Клиент {} не найден для бана", targetUsername);
            return false;
        }
        logger.info("Администратор {} забанил клиента {}", adminUsername, targetUsername);
        client.sendMsg("/banok - Вы заблокированы администратором " + adminUsername);
        client.disconnect();
        return true;
    }

    public AuthenticatedProvider getAuthenticatedProvider() {
        return authenticatedProvider;
    }

    public void listActiveClient(ClientAction clientAction) {
        List<String> activeClient = provider.listActiveClient();
        if (activeClient.size() == 1) {
            clientAction.sendMsg("Нет активных пользователей");
        } else {
            clientAction.sendMsg("Список активных пользователей: ");
            for (int i = 0; i < activeClient.size(); i++) {
                if (!clientAction.getUsername().equals(activeClient.get(i))) {
                    clientAction.sendMsg(" " + activeClient.get(i));
                }
            }
        }
    }

    public String lastActiveClient(String username) {
        String result = provider.lastActiveClient(username);
        if (result == null) {
            return "Не удалось найти данные пользователя " + username;
        }
        String[] token = result.split(" ");
        if (token[0].equals("Active")) {
            return username + " сейчас активен";
        }
        String dayActive = token[1];
        String timeActive = token[2];
        return username + " был активен " + dayActive + " в " + timeActive;
    }

    public boolean changeUsername(ClientAction clientAction, String newUsername) {
        if (provider.changeName(clientAction.getUsername(), newUsername)) {
            logger.info("Пользователь {} изменил имя на {} ", clientAction.getUsername(), newUsername);
            clientAction.setUsername(newUsername);
            return true;
        }
        return false;
    }

    public void createRoom(String nameRoom, String passRoom, ClientAction clientAction) {
        if (provider.checkUniqueRoom(nameRoom)) {
            clientAction.sendMsg("Комната с наименованием '" + nameRoom + "' уже есть");
        } else if (provider.checkQuantityRoom(clientAction.getUsername())) {
            clientAction.sendMsg("Вы уже создали 5 комнат. Один пользователь не может владеть больше 5 комнат.");
        } else if (provider.createRoom(nameRoom, passRoom, clientAction.getUsername())) {
            logger.info("Создана новая комната {}", nameRoom);
            roomManager.createRoom(nameRoom);
            connectClient(clientAction, nameRoom);
            clientAction.sendMsg("Комната с наименованием " + nameRoom + " создана. Вы автоматически перешли в новую комнату.");
        } else {
            clientAction.sendMsg("Не удалось создать комнату");
        }
    }

    public void enterRoom(String nameRoom, String passRoom, ClientAction clientAction) {
        if (provider.searchRoom(nameRoom, passRoom)) {
            connectClient(clientAction, nameRoom);
            provider.updateLastEntryRoom(nameRoom);
            clientAction.sendMsg("Вы вошли в комнату " + nameRoom);
            List<String> messageRoom = provider.historyMessage(nameRoom);
            if (!messageRoom.isEmpty()) {
                clientAction.sendMsg("История переписки за последние 3 дня ");
                for (int i = 0; i < messageRoom.size(); i++) {
                    String[] token = messageRoom.get(i).split(" ", 4);
                    String username = token[0];
                    String daySend = token[1];
                    String timeSend = token[2];
                    String message = token[3];
                    if (!daySend.equals(LocalDate.now().format(DateTimeFormatter.ofPattern("dd.MM.yyyy")))) {
                        timeSend = daySend + " в " + timeSend;
                    }
                    clientAction.sendMsg(username + " (" + timeSend + "): " + message);
                }
            }
            for (ClientAction c : roomManager.activeClientRoom(nameRoom)) {
                c.sendMsg("К чату подключился " + clientAction.getUsername());
            }
        } else {
            clientAction.sendMsg("Комната не найдена. Проверьте корректность имени/пароля.");
        }
    }

    public void listAvailableRoom(ClientAction clientAction) {
        if (roomManager.getRooms().isEmpty()) {
            clientAction.sendMsg("Доступных комнат нет");
            return;
        }
        clientAction.sendMsg("Список доступных комнат:");
        for (RoomManager.Room r : roomManager.getRooms()) {
            clientAction.sendMsg(" " + r.getNameRoom());
        }
    }

    public void expelClientRoom(ClientAction clientAction, String userName) {
        if (!provider.checkOwnerRoom(clientAction.getUsername(), clientAction.getCurrentRoom())) {
            clientAction.sendMsg("У вас нет прав на удаление пользователя " + userName + " из данной комнаты ");
            return;
        }
        if (clientAction.getUsername().equals(userName)) {
            clientAction.sendMsg("Вы не можете выгнать себя из комнаты");
            return;
        }
        ClientAction targetClient = roomManager.searchUser(userName);
        if (targetClient == null) {
            clientAction.sendMsg("Пользователь " + userName + " не найден в комнате " + clientAction.getCurrentRoom());
            return;
        }
        connectClient(targetClient, Constant.DEFAULT_ROOM);
        targetClient.sendMsg("Вас отключил от комнаты " + clientAction.getCurrentRoom() + " её владелиц. Вы перешли в общую комнату. ");
    }

    public void deleteRoom(ClientAction initiator, String roomName) {
        if (!provider.checkOwnerRoom(initiator.getUsername(), roomName)) {
            initiator.sendMsg("У вас нет прав на удаление комнаты " + roomName);
            return;
        }
        List<ClientAction> members = new ArrayList<>(roomManager.activeClientRoom(roomName));
        boolean allMoved = true;
        for (ClientAction member : members) {
            try {
                member.sendMsg("Комната " + roomName + " была удалена");
                connectClient(member, Constant.DEFAULT_ROOM);
            } catch (Exception e) {
                allMoved = false;
                logger.warn("Не удалось переместить {} из комнаты {}", member.getUsername(), roomName, e);
            }
        }
        if (allMoved) {
            roomManager.delRoom(roomName);
            provider.delRoom(roomName);
            logger.info("{} удалил комнату {}", initiator.getUsername(), roomName);
            initiator.sendMsg("Комната " + roomName + " удалена");
        } else {
            initiator.sendMsg("Ошибка: не все пользователи были перемещены");
        }
    }
}
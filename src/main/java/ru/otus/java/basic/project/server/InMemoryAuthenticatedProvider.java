package ru.otus.java.basic.project.server;

import java.util.*;
import org.apache.logging.log4j.*;

public class InMemoryAuthenticatedProvider implements AuthenticatedProvider {
    private Server server;
    private Provider provider;
    public static final Logger logger = LogManager.getLogger(InMemoryAuthenticatedProvider.class.getName());

    public InMemoryAuthenticatedProvider(Server server, Provider provider) {
        this.server = server;
        this.provider = provider;
    }

    @Override
    public void initialize(String username) {
        logger.info("Подключился новый пользователь: " + username);
    }

    @Override
    public boolean authenticate(ClientAction clientAction, String login, String password) {
        HashMap<String, List<String>> user = provider.searchUser(login, password);
        if (user.isEmpty()) {
            clientAction.sendMsg("Некорректный логин/пароль");
            return false;
        }
        String authUsername = user.keySet().iterator().next();
        List<String> roles = user.get(authUsername);
        if (server.isUsernameBusy(authUsername)) {
            clientAction.sendMsg("Указанная учетная запись уже используется");
            return false;
        }
        clientAction.setUsername(authUsername);
        clientAction.setRoles(roles);
        clientAction.sendMsg("/authok " + authUsername);
        initialize(authUsername);
        server.connectClient(clientAction, Constant.DEFAULT_ROOM);
        return true;
    }

    @Override
    public boolean register(ClientAction clientAction, String login, String password, String username) {
        if (login.length() < 4) {
            clientAction.sendMsg("Логин должен содержать 4+ символов");
            return false;
        }
        if (password.length() < 3) {
            clientAction.sendMsg("Пароль должен содержать 4+ символов");
            return false;
        }
        if (provider.checkUniqueLogin(login)) {
            clientAction.sendMsg("Такой логин уже занят");
            return false;
        }
        if (provider.checkUniqueUsername(username)) {
            clientAction.sendMsg("Такое имя пользователя уже занято");
            return false;
        }
        HashMap<String, List<String>> user = provider.createUser(login, password, username);
        String regUsername = user.keySet().iterator().next();
        List<String> roles = user.get(regUsername);
        clientAction.setUsername(regUsername);
        clientAction.setRoles(roles);
        clientAction.sendMsg("/regok " + username);
        initialize(username);
        server.connectClient(clientAction, Constant.DEFAULT_ROOM);
        return true;
    }
}

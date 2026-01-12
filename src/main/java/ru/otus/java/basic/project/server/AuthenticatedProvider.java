package ru.otus.java.basic.project.server;

public interface AuthenticatedProvider {
    void initialize(String username);

    boolean authenticate(ClientAction clientAction, String login, String password);

    boolean register(ClientAction clientAction, String login, String password, String username);
}

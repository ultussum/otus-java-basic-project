package ru.otus.java.basic.project.server;

public class Constant {
    public static final String ADMIN_ROLE = "ADMIN";

    public static final String DEFAULT_ROOM = "defaultRoom";

    public static final long INACTIVITY_TIMEOUT = 1_200_000L;
    public static final long CHECK_INTERVAL = 60_000L;

    public static final String COMMAND_AUTH = "/auth";
    public static final String COMMAND_REG = "/register";
    public static final String COMMAND_EXIT = "/exit";
    public static final String COMMAND_PRIVATE_MESSAGE = "/w";
    public static final String COMMAND_BLOCK = "/ban";
    public static final String COMMAND_ACTIVE_USER = "/activelist";
    public static final String COMMAND_CHANGE_NAME = "/changenick";
    public static final String COMMAND_LAST_ACTIVITY = "/last_activity";
    public static final String COMMAND_SHUTDOWN = "/shutdown";
    public static final String COMMAND_CREATE_ROOM = "/create";
    public static final String COMMAND_ENTER_ROOM = "/enter";
    public static final String COMMAND_DELETE_ROOM = "/delete";
    public static final String COMMAND_AVAILABLE_ROOMS = "/availablerooms";
    public static final String COMMAND_LEAVE_ROOM = "/leave";
    public static final String COMMAND_EXPEL_ROOM = "/expel";

    public  static  final String MESSAGE_INVALID_COMMAND = "Неверный формат команды ";
}

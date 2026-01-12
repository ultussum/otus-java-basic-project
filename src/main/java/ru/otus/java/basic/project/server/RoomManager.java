package ru.otus.java.basic.project.server;

import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

public class RoomManager {
    public static final Logger logger = LogManager.getLogger(RoomManager.class.getName());

    public class Room {
        private String nameRoom;
        private List<ClientAction> members;
        private List<String> messageRoom;

        public Room(String nameRoom) {
            this.nameRoom = nameRoom;
            this.members = new ArrayList<>();
            this.messageRoom = new ArrayList<>();
        }

        public String getNameRoom() {
            return nameRoom;
        }

        public List<ClientAction> getMembers() {
            return members;
        }

        public List<String> getMessageRoom() {
            return messageRoom;
        }

        public void setNameRoom(String nameRoom) {
            this.nameRoom = nameRoom;
        }

        public void addMembers(ClientAction clientAction) {
            members.add(clientAction);
        }

        public void delMembers(ClientAction clientAction) {
            members.remove(clientAction);
        }

        public void setMessageRoom(String message) {
            messageRoom.add(message);
        }
    }

    private List<Room> rooms;

    public RoomManager(List<String> roomsName) {
        this.rooms = addListRoom(roomsName);
    }

    public List<Room> getRooms() {
        return rooms;
    }

    public List<Room> addListRoom(List<String> roomsName) {
        List<Room> rooms = new ArrayList<>();
        rooms.add(new Room(Constant.DEFAULT_ROOM));
        if (roomsName == null || roomsName.isEmpty()) {
            logger.info("Список пользовательских комнат пустой");
            return rooms;
        }
        for (int i = 0; i < roomsName.size(); i++) {
            rooms.add(new Room(roomsName.get(i)));
        }
        logger.info("Комнаты сформированы");
        return rooms;
    }

    public boolean addConnectionRoom(ClientAction clientAction, String nameRoom) {
        for (Room r : rooms) {
            if (r.getNameRoom().equals(nameRoom)) {
                if (clientAction.getCurrentRoom() != null) {
                    delConnectionRoom(clientAction);
                }
                r.addMembers(clientAction);
                return true;
            }
        }
        return false;
    }

    public void delConnectionRoom(ClientAction clientAction) {
        for (Room r : rooms) {
            if (clientAction.getCurrentRoom().equals(r.getNameRoom())) {
                r.delMembers(clientAction);
            }
        }
    }

    public ClientAction searchUser(String username) {
        for (Room r : rooms) {
            for (ClientAction c : r.getMembers()) {
                if (c.getUsername().equals(username)) {
                    return c;
                }
            }
        }
        return null;
    }

    public List<ClientAction> activeClientRoom(String nameRoom) {
        for (Room r : rooms) {
            if (r.getNameRoom().equals(nameRoom)) {
                return r.getMembers();
            }
        }
        return null;
    }

    public void createRoom(String nameRoom) {
        rooms.add(new Room(nameRoom));
    }

    public void delRoom(String nameRoom) {
        for (Room r : rooms) {
            if (r.getNameRoom().equals(nameRoom)) {
                rooms.remove(r);
                break;
            }
        }

    }

    public List<ClientAction> allClient() {
        List<ClientAction> clients = new CopyOnWriteArrayList<>();
        for (Room r : rooms) {
            for (ClientAction c : r.getMembers()) {
                clients.add(c);
            }
        }
        return clients;
    }

}

package io.github.nimamokhtarian.navbot.storage;

import io.github.nimamokhtarian.navbot.model.Manager;

public interface ManagerStorage {
    Manager load();

    void save(Manager manager);
}

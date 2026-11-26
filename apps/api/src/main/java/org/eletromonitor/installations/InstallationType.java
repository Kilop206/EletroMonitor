package org.eletromonitor.installations;

enum InstallationType {
    UNIT, BUILDING, FLOOR, SPACE, CIRCUIT, EQUIPMENT;

    boolean acceptsParent(InstallationType parent) {
        return switch (this) {
            case UNIT -> parent == null;
            case BUILDING -> parent == UNIT;
            case FLOOR -> parent == BUILDING;
            case SPACE -> parent == BUILDING || parent == FLOOR;
            case CIRCUIT -> parent == SPACE;
            case EQUIPMENT -> parent == SPACE || parent == CIRCUIT;
        };
    }
}

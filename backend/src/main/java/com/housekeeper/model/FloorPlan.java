package com.housekeeper.model;

import java.util.List;

public class FloorPlan {
    public long id;
    public String name;
    public String description;
    public int canvasWidth;
    public int canvasHeight;
    public String backgroundColor;
    public String backgroundImage;
    public boolean isDefault;
    public int version;
    public List<FloorPlanElement> elements;
}

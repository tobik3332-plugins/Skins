package cz.skins.model;

import org.bukkit.profile.PlayerTextures;

public class SkinData {

    private final String id;
    private String displayName;
    private final String url;
    private final PlayerTextures.SkinModel model;

    public SkinData(String id, String displayName, String url, PlayerTextures.SkinModel model) {
        this.id = id;
        this.displayName = displayName;
        this.url = url;
        this.model = model;
    }

    public String getId() {
        return id;
    }

    public String getDisplayName() {
        return displayName;
    }

    public void setDisplayName(String displayName) {
        this.displayName = displayName;
    }

    public String getUrl() {
        return url;
    }

    public PlayerTextures.SkinModel getModel() {
        return model;
    }
}

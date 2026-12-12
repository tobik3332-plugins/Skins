package cz.skins.model;

import org.bukkit.profile.PlayerTextures;

public class SkinData {

    private final String id;
    private String displayName;
    private final String url;
    private final PlayerTextures.SkinModel model;
    private final String textureValue;
    private final String textureSignature;

    public SkinData(String id, String displayName, String url, PlayerTextures.SkinModel model,
                    String textureValue, String textureSignature) {
        this.id = id;
        this.displayName = displayName;
        this.url = url;
        this.model = model;
        this.textureValue = textureValue;
        this.textureSignature = textureSignature;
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

    public String getTextureValue() {
        return textureValue;
    }

    public String getTextureSignature() {
        return textureSignature;
    }

    public boolean hasSignedTexture() {
        return textureValue != null && !textureValue.isBlank()
                && textureSignature != null && !textureSignature.isBlank();
    }
}

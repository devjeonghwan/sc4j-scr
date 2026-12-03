package org.fogofwarlabs.sc4j.scr.data.resource;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.client.ui.definition.ControlKindRegistry;
import org.fogofwarlabs.sc4j.engine.client.ui.definition.DialogDefinition;
import org.fogofwarlabs.sc4j.engine.resource.RawFile;
import org.fogofwarlabs.sc4j.engine.resource.ResourceFiles;
import org.fogofwarlabs.sc4j.engine.resource.ResourceKey;
import org.fogofwarlabs.sc4j.engine.resource.ResourceNotFoundException;
import org.fogofwarlabs.sc4j.engine.resource.ResourceProvider;
import org.fogofwarlabs.sc4j.engine.resource.ResourceType;
import org.fogofwarlabs.sc4j.engine.resource.ResourceTypes;
import org.fogofwarlabs.sc4j.engine.resource.graphics.Palette;
import org.fogofwarlabs.sc4j.engine.resource.graphics.SpriteSheet;
import org.fogofwarlabs.sc4j.engine.resource.graphics.TextureSheet;
import org.fogofwarlabs.sc4j.engine.resource.graphics.TileGraphics;
import org.fogofwarlabs.sc4j.engine.resource.text.FontFace;
import org.fogofwarlabs.sc4j.engine.resource.text.StringTable;
import org.fogofwarlabs.sc4j.scr.content.ScrAddedGraphics;
import org.fogofwarlabs.sc4j.scr.content.ScrAddedImage;
import org.fogofwarlabs.sc4j.scr.data.format.casc.AssetResolver;
import org.fogofwarlabs.sc4j.scr.data.format.casc.CascStorage;
import org.fogofwarlabs.sc4j.scr.data.format.image.AnimFile;
import org.fogofwarlabs.sc4j.scr.data.resource.dialog.ScrControlKinds;
import org.fogofwarlabs.sc4j.scr.data.resource.dialog.ScrDialogFormat;
import org.fogofwarlabs.sc4j.scr.data.resource.dialog.ScrDialogImportUtils;
import org.fogofwarlabs.sc4j.scr.data.resource.importer.AnimTextureUtils;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.util.HashMap;
import java.util.Map;

/**
 * Provides the resources of a StarCraft: Remastered installation as model objects: it reads the CASC storage and imports GRP, PCX,
 * {@code .wpe}, tileset, {@code .tbl}, font and interface files and the HD anims ({@link ScrResourceKeys} names the keys) through the SC:R
 * loaders ({@link ScrResourceLoaders}). It offers the engine types {@link ResourceTypes#SPRITE_SHEET}, {@link ResourceTypes#TEXTURE_SHEET},
 * {@link ResourceTypes#PALETTE}, {@link ResourceTypes#TILE_GRAPHICS}, {@link ResourceTypes#STRING_TABLE}, {@link ResourceTypes#FONT} and
 * {@link ResourceTypes#FILE} (the interface files, which the SC:R dialog format reads, {@link ScrDialogFormat}, the files of the storage and the
 * assets of a quality, skin and locale), and the SC:R type {@link ScrResourceTypes#SKIN}; sounds are not offered. The SD, HD and HD2 qualities
 * and the skins (such as Carbot) are resolved here: a texture sheet or asset key names the quality and skin, and the provider keeps the
 * {@link ScrSkin} of a texture sheet key. The SC:R loaders read the raw files without a {@link RawFile} copy ({@link #readFile(ResourceKey)}),
 * test them without reading them ({@link #containsFile}) and read the interface files as dialog definitions ({@link #readDialog(String)}).
 * <p>
 * A provider reads an open storage that its owner closes. The provider may be shared by loader threads: the loads are synchronized, except the
 * texture sheet, storage file and asset loads, which run in parallel on the thread-safe storage. Imported objects are kept by key and returned
 * again, except texture sheets (their blocks are uploaded once and dropped) and storage files and assets.
 */
public final class ScrResourceProvider implements ResourceProvider {
    private static final @NotNull String TILESET_FOLDER = "tileset/";
    private static final @NotNull String FONT_FOLDER = "font/";
    /**
     * The locale of the asset resolver of an unlocalized asset key, whose unlocalized candidates do not use it.
     */
    private static final @NotNull String ASSET_LOCALE = "enUS";
    /**
     * The skin folder of an asset key that names a skin ends with this separator.
     */
    private static final @NotNull String SKIN_FOLDER_SUFFIX = "/";
    /**
     * The segments of a texture sheet key after its prefix: quality, skin and image.
     */
    private static final int TEXTURE_KEY_SEGMENTS = 3;
    /**
     * The segments of a skin key after its prefix: quality and skin.
     */
    private static final int SKIN_KEY_SEGMENTS = 2;
    /**
     * The segments of an asset key before its path: quality, skin and locale.
     */
    private static final int ASSET_KEY_SEGMENTS = 3;
    /**
     * The segment of an asset key that holds its locale.
     */
    private static final int ASSET_LOCALE_SEGMENT = 2;

    /**
     * Loads the resource of one type under a key.
     *
     * @param <T> the model type
     */
    @FunctionalInterface
    private interface KeyLoader<T> {
        /**
         * Loads a resource.
         *
         * @param key the key of the resource
         * @return the resource
         * @throws ResourceNotFoundException if the provider has no resource of the type under the key
         * @throws IOException               if the resource cannot be read
         */
        @NotNull T load(@NotNull ResourceKey key) throws IOException;
    }

    /**
     * Reads the files of the storage for the load of one resource: a missing file is a missing resource of its type and key.
     */
    private static final class KeyFiles implements ResourceFiles {
        private final @NotNull CascStorage storage;
        private final @NotNull ResourceType<?> type;
        private final @NotNull ResourceKey key;

        private KeyFiles(@NotNull CascStorage storage, @NotNull ResourceType<?> type, @NotNull ResourceKey key) {
            this.storage = storage;
            this.type    = type;
            this.key     = key;
        }

        /**
         * @return the location of the files, for diagnostics: the installation folder of the storage
         */
        @Override
        public @NotNull String getLocation() {
            return this.storage.getInstallRoot().toString();
        }

        /**
         * Reads one file.
         *
         * @param path the path of the file
         * @return the file contents
         * @throws ResourceNotFoundException if the storage has no such file
         * @throws IOException               if the file cannot be read
         */
        @Override
        public byte @NotNull [] read(@NotNull String path) throws IOException {
            if (!this.storage.hasFile(path)) {
                throw ResourceNotFoundException.create(this.type, this.key);
            }

            return this.storage.readFile(path);
        }
    }

    /**
     * Creates a {@link ScrResourceProvider} instance on a borrowed open storage.
     *
     * @param storage the open storage; its owner closes it after the provider
     * @return the created {@link ScrResourceProvider} instance
     */
    public static @NotNull ScrResourceProvider borrow(@NotNull CascStorage storage) {
        return new ScrResourceProvider(storage);
    }

    /**
     * Creates a {@link ScrResourceProvider} instance over an open storage that it does not own, which also reads the frames of the added images
     * of a game ({@link #setAddedGraphics}).
     *
     * @param storage       the open storage, closed by its owner
     * @param addedGraphics the added graphics of the game whose images the provider loads
     * @return the created {@link ScrResourceProvider} instance
     */
    public static @NotNull ScrResourceProvider borrow(@NotNull CascStorage storage, @NotNull ScrAddedGraphics addedGraphics) {
        ScrResourceProvider provider = borrow(storage);

        provider.setAddedGraphics(addedGraphics);

        return provider;
    }

    private static @NotNull String getPath(@NotNull ResourceKey key, @NotNull String prefix, @NotNull ResourceType<?> type) throws ResourceNotFoundException {
        String name = key.getName();

        if (!name.startsWith(prefix) || name.length() == prefix.length()) {
            throw ResourceNotFoundException.create(type, key);
        }

        return name.substring(prefix.length());
    }

    /**
     * Reads the image id of an image key: the number after its prefix.
     *
     * @param key the image key
     * @return the added image id the key names
     * @throws ResourceNotFoundException if the key has another prefix or its name is not a number
     */
    private static int parseImageId(@NotNull ResourceKey key) throws ResourceNotFoundException {
        try {
            return Integer.parseInt(getPath(key, ScrResourceKeys.IMAGE_PREFIX, ResourceTypes.SPRITE_SHEET));
        } catch (NumberFormatException exception) {
            throw ResourceNotFoundException.create(ResourceTypes.SPRITE_SHEET, key);
        }
    }

    private static @Nullable String toSkinName(@NotNull String segment) {
        return ScrResourceKeys.STANDARD_SKIN.equals(segment) ? null : segment;
    }


    private final @NotNull CascStorage storage;
    private @NotNull ScrAddedGraphics addedGraphics;

    private final @NotNull Map<@NotNull ResourceType<?>, @NotNull KeyLoader<?>> loaders;

    private final @NotNull Map<ResourceKey, SpriteSheet> spriteSheets;
    private final @NotNull Map<ResourceKey, Palette> palettes;
    private final @NotNull Map<ResourceKey, TileGraphics> tileGraphics;
    private final @NotNull Map<ResourceKey, StringTable> stringTables;
    private final @NotNull Map<ResourceKey, FontFace> fonts;
    private final @NotNull Map<ResourceKey, RawFile> files;
    private final @NotNull Map<ResourceKey, ScrSkin> skins;

    private ScrResourceProvider(@NotNull CascStorage storage) {
        this.storage       = storage;
        this.addedGraphics = new ScrAddedGraphics(0);

        this.loaders = Map.of(ResourceTypes.SPRITE_SHEET, this::loadSpriteSheet,
                              ResourceTypes.TEXTURE_SHEET, this::loadTextureSheet,
                              ResourceTypes.PALETTE, this::loadPalette,
                              ResourceTypes.TILE_GRAPHICS, this::loadTileGraphics,
                              ResourceTypes.STRING_TABLE, this::loadStringTable,
                              ResourceTypes.FONT, this::loadFont,
                              ResourceTypes.FILE, this::loadFile,
                              ScrResourceTypes.SKIN, this::loadSkin);

        this.spriteSheets = new HashMap<>();
        this.palettes     = new HashMap<>();
        this.tileGraphics = new HashMap<>();
        this.stringTables = new HashMap<>();
        this.fonts        = new HashMap<>();
        this.files        = new HashMap<>();
        this.skins        = new HashMap<>();
    }

    /**
     * @return the added graphics whose images the provider loads; without a game, a registration without entries
     */
    public synchronized @NotNull ScrAddedGraphics getAddedGraphics() {
        return this.addedGraphics;
    }

    /**
     * Sets the added graphics whose images the provider loads: an image key ({@link ScrResourceKeys#ofImage}) of an added image reads the SD
     * GRP of the mod files ({@link ScrModGraphics}), and a texture key ({@link ScrResourceKeys#ofTexture}) the ANIM file of the quality, or the
     * base image's installed anim when the mod gives none.
     *
     * @param addedGraphics the added graphics, shared and read when an image is loaded
     */
    public synchronized void setAddedGraphics(@NotNull ScrAddedGraphics addedGraphics) {
        this.addedGraphics = addedGraphics;
    }


    /**
     * Loads a resource.
     * <p>
     * The provider dispatches on the type to its loader of the type; a type it does not offer, such as {@link ResourceTypes#SOUND}, is a missing
     * resource.
     *
     * @param <T>  the model type
     * @param type the resource type
     * @param key  the key of the resource
     * @return the resource
     * @throws ResourceNotFoundException if the provider has no resource of the type under the key, or does not offer the type
     * @throws IOException               if the resource cannot be read
     */
    @Override
    public <T> @NotNull T load(@NotNull ResourceType<T> type, @NotNull ResourceKey key) throws IOException {
        KeyLoader<?> loader = this.loaders.get(type);

        if (loader == null) {
            throw ResourceNotFoundException.create(type, key);
        }

        return type.cast(loader.load(key));
    }

    /**
     * Checks whether the storage has a file, without reading it: the raw file ({@link ResourceTypes#FILE}) under its file key
     * ({@link ScrResourceKeys#ofFile}).
     *
     * @param path the CASC path, such as {@code TileSet/foliage.bin}
     * @return {@code true} if the storage has a file at the path, {@code false} otherwise
     */
    public boolean containsFile(@NotNull String path) {
        return this.containsFile(ScrResourceKeys.ofFile(path));
    }

    /**
     * Checks whether the provider has a raw file ({@link ResourceTypes#FILE}) under a key, without reading it.
     *
     * @param key the key of the file, such as a file key ({@link ScrResourceKeys#ofFile}) or an asset key ({@link ScrResourceKeys#ofAsset})
     * @return {@code true} if the provider has a file under the key, {@code false} otherwise
     */
    public boolean containsFile(@NotNull ResourceKey key) {
        return this.findFilePath(key) != null;
    }

    /**
     * Reads the contents of the raw file ({@link ResourceTypes#FILE}) under a key when the provider has one, in one storage read.
     *
     * @param key the key of the file, such as a file key ({@link ScrResourceKeys#ofFile}) or an asset key ({@link ScrResourceKeys#ofAsset})
     * @return the file contents, or {@code null} if the provider has no file under the key
     * @throws IOException if the file cannot be read
     */
    public byte @Nullable [] findFile(@NotNull ResourceKey key) throws IOException {
        String path = this.findFilePath(key);

        return path == null ? null : this.storage.readFile(path);
    }

    /**
     * Reads the contents of a file of the storage: the raw file ({@link ResourceTypes#FILE}) under its file key ({@link ScrResourceKeys#ofFile}),
     * in one storage read.
     *
     * @param path the CASC path, such as {@code tileset/jungle.cv5}
     * @return the file contents
     * @throws ResourceNotFoundException if the storage has no file at the path
     * @throws IOException               if the file cannot be read
     */
    public byte @NotNull [] readFile(@NotNull String path) throws IOException {
        return this.readFile(ScrResourceKeys.ofFile(path));
    }

    /**
     * Reads the contents of the raw file ({@link ResourceTypes#FILE}) under a key in one storage read: the same contents as {@link #load}, without
     * the copy that a {@link RawFile} keeps.
     *
     * @param key the key of the file, such as a file key ({@link ScrResourceKeys#ofFile}) or an asset key ({@link ScrResourceKeys#ofAsset})
     * @return the file contents
     * @throws ResourceNotFoundException if the provider has no file under the key
     * @throws IOException               if the file cannot be read
     */
    public byte @NotNull [] readFile(@NotNull ResourceKey key) throws IOException {
        return this.storage.readFile(this.requireFilePath(key));
    }

    /**
     * Reads an interface file of {@code SD/rez} ({@link ResourceTypes#FILE} under its dialog key, {@link ScrResourceKeys#ofDialog}) and creates
     * its dialog definition with the running mod's overlay of it ({@link ScrDialogFormat}); the file may name the SC:R control kinds
     * ({@link ScrControlKinds}).
     *
     * @param name the file name without {@code .ui.json}, for example {@code gluMain}
     * @return the dialog definition
     * @throws ResourceNotFoundException if the storage has no interface file of the name
     * @throws IOException               if the file or the overlay cannot be read or is malformed
     */
    public @NotNull DialogDefinition readDialog(@NotNull String name) throws IOException {
        return this.readDialog(name, ScrControlKinds.createRegistry());
    }

    /**
     * Reads an interface file of {@code SD/rez} ({@link ResourceTypes#FILE} under its dialog key, {@link ScrResourceKeys#ofDialog}) and creates
     * its dialog definition with the running mod's overlay of it ({@link ScrDialogFormat}).
     *
     * @param name  the file name without {@code .ui.json}, for example {@code gluMain}
     * @param kinds the control kinds the file may name
     * @return the dialog definition
     * @throws ResourceNotFoundException if the storage has no interface file of the name
     * @throws IOException               if the file or the overlay cannot be read or is malformed
     */
    public @NotNull DialogDefinition readDialog(@NotNull String name, @NotNull ControlKindRegistry kinds) throws IOException {
        return new ScrDialogFormat().read(this.load(ResourceTypes.FILE, ScrResourceKeys.ofDialog(name)), name, kinds);
    }

    /**
     * Loads a sprite sheet: an added image ({@link ScrResourceKeys#ofImage}, its mod frames), a GRP file or an indexed PCX picture. A native
     * image names its GRP file through its {@code VisualProperties.SPRITE_SHEET} value, and so does an added image without mod frames.
     *
     * @param key the key of the sprite sheet
     * @return the sprite sheet
     * @throws ResourceNotFoundException if the key has another prefix, names no added image with mod frames or no file of the storage
     * @throws IOException               if the sprite sheet cannot be read
     */
    private synchronized @NotNull SpriteSheet loadSpriteSheet(@NotNull ResourceKey key) throws IOException {
        SpriteSheet sheet = this.spriteSheets.get(key);

        if (sheet != null) {
            return sheet;
        }

        String name = key.getName();

        if (name.startsWith(ScrResourceKeys.IMAGE_PREFIX)) {
            int imageId = parseImageId(key);
            ScrModGraphics graphics = this.addedGraphics.containsImage(imageId) ? this.addedGraphics.getImage(imageId).getGraphics() : null;

            if (graphics == null) {
                throw ResourceNotFoundException.create(ResourceTypes.SPRITE_SHEET, key);
            }

            sheet = graphics.loadSheet();
        } else if (name.startsWith(ScrResourceKeys.GRP_PREFIX)) {
            sheet = ScrResourceLoaders.GRP_SHEET.load(this.createFiles(ResourceTypes.SPRITE_SHEET, key),
                                                      getPath(key, ScrResourceKeys.GRP_PREFIX, ResourceTypes.SPRITE_SHEET));
        } else {
            sheet = ScrResourceLoaders.PCX_SHEET.load(this.createFiles(ResourceTypes.SPRITE_SHEET, key),
                                                      getPath(key, ScrResourceKeys.PCX_PREFIX, ResourceTypes.SPRITE_SHEET));
        }

        this.spriteSheets.put(key, sheet);

        return sheet;
    }

    /**
     * Loads a texture sheet: the HD anim of an image in a quality and skin ({@link ScrResourceKeys#ofTexture}), its layers as
     * block-compressed textures.
     *
     * @param key the key of the texture sheet
     * @return the texture sheet, a new one per call
     * @throws ResourceNotFoundException if the key is not a texture sheet key or the installation has no anim for the image
     * @throws IOException               if the skin or the anim cannot be read, or the anim is not a single-entry HD anim
     */
    private @NotNull TextureSheet loadTextureSheet(@NotNull ResourceKey key) throws IOException {
        String[] segments = getPath(key, ScrResourceKeys.TEXTURE_PREFIX, ResourceTypes.TEXTURE_SHEET)
                .split(String.valueOf(ResourceKey.SEGMENT_SEPARATOR));
        AssetResolver.AssetSet quality;
        int imageId;

        try {
            quality = AssetResolver.AssetSet.valueOf(segments[0]);
            imageId = Integer.parseInt(segments[segments.length - 1]);
        } catch (IllegalArgumentException exception) {
            throw ResourceNotFoundException.create(ResourceTypes.TEXTURE_SHEET, key);
        }

        if (segments.length != TEXTURE_KEY_SEGMENTS || !quality.isHd()) {
            throw ResourceNotFoundException.create(ResourceTypes.TEXTURE_SHEET, key);
        }

        ScrAddedGraphics added = this.getAddedGraphics();

        if (added.containsImage(imageId)) {
            ScrAddedImage image = added.getImage(imageId);
            AnimFile animation = image.getGraphics() == null ? null : image.getGraphics().readAnimation(quality);

            return animation == null
                   ? this.loadTextureSheet(ScrResourceKeys.ofTexture(quality, toSkinName(segments[1]), image.getBaseImage()))
                   : AnimTextureUtils.createSheet(animation);
        }

        ScrSkin skin = this.loadSkin(ScrResourceKeys.ofSkin(quality, toSkinName(segments[1])));
        String path = skin.findAnimationPath(this.storage, imageId);

        if (path == null) {
            throw ResourceNotFoundException.create(ResourceTypes.TEXTURE_SHEET, key);
        }

        try {
            return ScrResourceLoaders.ANIM_SHEET.load(this.createFiles(ResourceTypes.TEXTURE_SHEET, key), path);
        } catch (ResourceNotFoundException exception) {
            throw exception;
        } catch (IOException exception) {
            throw Exceptions.newIOException(exception, "{0}: {1}", path, exception.getMessage());
        }
    }

    /**
     * Loads the HD skin of a quality and skin name ({@link ScrResourceKeys#ofSkin}), read once and kept.
     *
     * @param key the key of the skin
     * @return the skin
     * @throws ResourceNotFoundException if the key is not a skin key of an HD quality
     * @throws IOException               if {@code images.rel} or the skin list is missing or malformed
     */
    private synchronized @NotNull ScrSkin loadSkin(@NotNull ResourceKey key) throws IOException {
        ScrSkin skin = this.skins.get(key);

        if (skin != null) {
            return skin;
        }

        String[] segments = getPath(key, ScrResourceKeys.SKIN_PREFIX, ScrResourceTypes.SKIN).split(String.valueOf(ResourceKey.SEGMENT_SEPARATOR));
        AssetResolver.AssetSet quality;

        try {
            quality = AssetResolver.AssetSet.valueOf(segments[0]);
        } catch (IllegalArgumentException exception) {
            throw ResourceNotFoundException.create(ScrResourceTypes.SKIN, key);
        }

        if (segments.length != SKIN_KEY_SEGMENTS || !quality.isHd()) {
            throw ResourceNotFoundException.create(ScrResourceTypes.SKIN, key);
        }

        skin = ScrSkin.create(this.storage, quality, toSkinName(segments[1]));
        this.skins.put(key, skin);

        return skin;
    }

    /**
     * Loads a palette: the {@code 256} opaque colours of a {@code .wpe} file.
     *
     * @param key the key of the palette ({@link ScrResourceKeys#ofPalette})
     * @return the palette
     * @throws ResourceNotFoundException if the key has another prefix or names no file of the storage
     * @throws IOException               if the palette cannot be read
     */
    private synchronized @NotNull Palette loadPalette(@NotNull ResourceKey key) throws IOException {
        Palette palette = this.palettes.get(key);

        if (palette == null) {
            palette = ScrResourceLoaders.PALETTE.load(this.createFiles(ResourceTypes.PALETTE, key),
                                                      getPath(key, ScrResourceKeys.PALETTE_PREFIX, ResourceTypes.PALETTE));
            this.palettes.put(key, palette);
        }

        return palette;
    }

    /**
     * Loads the graphics of a tileset: its megatiles composed from its minitiles.
     *
     * @param key the key of the tileset ({@link ScrResourceKeys#ofTileset})
     * @return the tile graphics
     * @throws ResourceNotFoundException if the key has another prefix or names no tileset of the storage
     * @throws IOException               if the tile graphics cannot be read
     */
    private synchronized @NotNull TileGraphics loadTileGraphics(@NotNull ResourceKey key) throws IOException {
        TileGraphics graphics = this.tileGraphics.get(key);

        if (graphics == null) {
            String path = TILESET_FOLDER + getPath(key, ScrResourceKeys.TILESET_PREFIX, ResourceTypes.TILE_GRAPHICS);

            graphics = ScrResourceLoaders.TILE_GRAPHICS.load(this.createFiles(ResourceTypes.TILE_GRAPHICS, key), path);
            this.tileGraphics.put(key, graphics);
        }

        return graphics;
    }

    /**
     * Loads a string table: the strings of a {@code .tbl} file, each byte one ISO-8859-1 character.
     *
     * @param key the key of the string table ({@link ScrResourceKeys#ofTable})
     * @return the string table
     * @throws ResourceNotFoundException if the key has another prefix or names no file of the storage
     * @throws IOException               if the string table cannot be read
     */
    private synchronized @NotNull StringTable loadStringTable(@NotNull ResourceKey key) throws IOException {
        StringTable table = this.stringTables.get(key);

        if (table == null) {
            table = ScrResourceLoaders.STRING_TABLE.load(this.createFiles(ResourceTypes.STRING_TABLE, key),
                                                         getPath(key, ScrResourceKeys.TABLE_PREFIX, ResourceTypes.STRING_TABLE));
            this.stringTables.put(key, table);
        }

        return table;
    }

    /**
     * Loads a font face: a game font and its distance-field atlas.
     *
     * @param key the key of the font ({@link ScrResourceKeys#ofFont})
     * @return the font face
     * @throws ResourceNotFoundException if the key has another prefix or names no font of the storage
     * @throws IOException               if the font cannot be read
     */
    private synchronized @NotNull FontFace loadFont(@NotNull ResourceKey key) throws IOException {
        FontFace font = this.fonts.get(key);

        if (font == null) {
            font = ScrResourceLoaders.FONT.load(this.createFiles(ResourceTypes.FONT, key),
                                                FONT_FOLDER + getPath(key, ScrResourceKeys.FONT_PREFIX, ResourceTypes.FONT));
            this.fonts.put(key, font);
        }

        return font;
    }

    /**
     * Loads a raw file: a file of the storage ({@link ScrResourceKeys#ofFile}), an asset of a quality, skin and locale
     * ({@link ScrResourceKeys#ofAsset}) or an interface file of {@code SD/rez} ({@link ScrResourceKeys#ofDialog}), whose location ends with
     * {@value ScrDialogFormat#FILE_SUFFIX}, so a dialog format registry reads it with the SC:R dialog format ({@link ScrDialogFormat}), which
     * applies the running mod's overlay. Only the interface files are kept.
     *
     * @param key the key of the file
     * @return the file
     * @throws ResourceNotFoundException if the key has another prefix or names no file of the storage
     * @throws IOException               if the file cannot be read
     */
    private @NotNull RawFile loadFile(@NotNull ResourceKey key) throws IOException {
        if (key.getName().startsWith(ScrResourceKeys.DIALOG_PREFIX)) {
            return this.loadDialog(key);
        }

        String path = this.requireFilePath(key);

        return new RawFile(path, this.storage.readFile(path));
    }

    /**
     * Finds the storage path of a raw file: the path of a file key, the first locally available candidate of an asset key
     * ({@link #resolveAsset}) or the interface file of a dialog key.
     *
     * @param key the key of the file
     * @return the storage path, or {@code null} if the key names no raw file or the storage has no file at its path
     */
    private @Nullable String findFilePath(@NotNull ResourceKey key) {
        String name = key.getName();

        if (name.startsWith(ScrResourceKeys.ASSET_PREFIX)) {
            return this.resolveAsset(name.substring(ScrResourceKeys.ASSET_PREFIX.length()), false);
        }

        if (name.startsWith(ScrResourceKeys.ENCODED_ASSET_PREFIX)) {
            return this.resolveAsset(name.substring(ScrResourceKeys.ENCODED_ASSET_PREFIX.length()), true);
        }

        String path;

        if (name.startsWith(ScrResourceKeys.FILE_PREFIX)) {
            path = name.substring(ScrResourceKeys.FILE_PREFIX.length());
        } else if (name.startsWith(ScrResourceKeys.ENCODED_FILE_PREFIX)) {
            path = ScrResourceKeys.decodePath(name.substring(ScrResourceKeys.ENCODED_FILE_PREFIX.length()));
        } else if (name.startsWith(ScrResourceKeys.DIALOG_PREFIX)) {
            path = ScrDialogImportUtils.getPath(name.substring(ScrResourceKeys.DIALOG_PREFIX.length()));
        } else {
            return null;
        }

        return path != null && this.storage.hasFile(path) ? path : null;
    }

    /**
     * Finds the storage path of a raw file, which must exist ({@link #findFilePath}).
     *
     * @param key the key of the file
     * @return the storage path
     * @throws ResourceNotFoundException if the key names no raw file or the storage has no file at its path
     */
    private @NotNull String requireFilePath(@NotNull ResourceKey key) throws ResourceNotFoundException {
        String path = this.findFilePath(key);

        if (path == null) {
            throw ResourceNotFoundException.create(ResourceTypes.FILE, key);
        }

        return path;
    }

    /**
     * Resolves an asset key ({@link ScrResourceKeys#ofAsset}) to the first locally available candidate of its path: of its locale, of
     * {@code enUS}, then unlocalized ({@link AssetResolver#resolveLocalized}), or the unlocalized ones only for {@value ScrResourceKeys#UNLOCALIZED}
     * ({@link AssetResolver#resolve}).
     *
     * @param segments the name of the key after its prefix: quality, skin, locale and path
     * @param encoded  whether the path is held as hexadecimal digits ({@value ScrResourceKeys#ENCODED_ASSET_PREFIX})
     * @return the storage path, or {@code null} if the name is not an asset name or no candidate of its path is locally available
     */
    private @Nullable String resolveAsset(@NotNull String segments, boolean encoded) {
        String[] parts = segments.split(String.valueOf(ResourceKey.SEGMENT_SEPARATOR), ASSET_KEY_SEGMENTS + 1);
        AssetResolver.AssetSet quality;

        try {
            quality = AssetResolver.AssetSet.valueOf(parts[0]);
        } catch (IllegalArgumentException exception) {
            return null;
        }

        if (parts.length != ASSET_KEY_SEGMENTS + 1) {
            return null;
        }

        String path = encoded ? ScrResourceKeys.decodePath(parts[ASSET_KEY_SEGMENTS]) : parts[ASSET_KEY_SEGMENTS];

        if (path == null) {
            return null;
        }

        String skin = toSkinName(parts[1]);
        String locale = parts[ASSET_LOCALE_SEGMENT];
        boolean localized = !ScrResourceKeys.UNLOCALIZED.equals(locale);
        AssetResolver resolver = new AssetResolver(this.storage, quality, skin == null ? "" : skin + SKIN_FOLDER_SUFFIX,
                                                   localized ? locale : ASSET_LOCALE);

        return localized ? resolver.resolveLocalized(path) : resolver.resolve(path);
    }

    /**
     * Loads an interface file of {@code SD/rez} ({@link ScrResourceKeys#ofDialog}), read once and kept.
     *
     * @param key the key of the interface file
     * @return the interface file
     * @throws ResourceNotFoundException if the key is not a dialog key or names no interface file of the storage
     * @throws IOException               if the file cannot be read
     */
    private synchronized @NotNull RawFile loadDialog(@NotNull ResourceKey key) throws IOException {
        RawFile file = this.files.get(key);

        if (file == null) {
            String path = ScrDialogImportUtils.getPath(getPath(key, ScrResourceKeys.DIALOG_PREFIX, ResourceTypes.FILE));

            file = new RawFile(path, this.createFiles(ResourceTypes.FILE, key).read(path));
            this.files.put(key, file);
        }

        return file;
    }

    private @NotNull ResourceFiles createFiles(@NotNull ResourceType<?> type, @NotNull ResourceKey key) {
        return new KeyFiles(this.storage, type, key);
    }
}

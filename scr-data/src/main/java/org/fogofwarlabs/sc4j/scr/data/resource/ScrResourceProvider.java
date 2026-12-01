package org.fogofwarlabs.sc4j.scr.data.resource;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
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
import org.fogofwarlabs.sc4j.scr.data.format.dat.DatTable;
import org.fogofwarlabs.sc4j.scr.data.format.dat.ImagesDat;
import org.fogofwarlabs.sc4j.scr.data.format.image.AnimFile;
import org.fogofwarlabs.sc4j.scr.data.format.text.TblFile;
import org.fogofwarlabs.sc4j.scr.data.resource.dialog.ScrDialogFormat;
import org.fogofwarlabs.sc4j.scr.data.resource.dialog.ScrDialogImportUtils;
import org.fogofwarlabs.sc4j.scr.data.resource.importer.AnimTextureUtils;
import org.fogofwarlabs.sc4j.scr.data.type.ScrImageTypeView;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.Map;

/**
 * Provides the resources of a StarCraft: Remastered installation as model objects: it reads the CASC storage and imports GRP, PCX,
 * {@code .wpe}, tileset, {@code .tbl}, font and interface files and the HD anims ({@link ScrResourceKeys} names the keys) through the SC:R
 * loaders ({@link ScrResourceLoaders}). It offers the engine types {@link ResourceTypes#SPRITE_SHEET}, {@link ResourceTypes#TEXTURE_SHEET},
 * {@link ResourceTypes#PALETTE}, {@link ResourceTypes#TILE_GRAPHICS}, {@link ResourceTypes#STRING_TABLE}, {@link ResourceTypes#FONT} and
 * {@link ResourceTypes#FILE} (the interface files, which the SC:R dialog format reads, {@link ScrDialogFormat}), and the SC:R type
 * {@link ScrResourceTypes#SKIN}; sounds are not offered. The SD, HD and HD2 qualities and the skins (such as Carbot) are resolved here: a
 * texture sheet key names the quality and skin, whose {@link ScrSkin} the provider keeps.
 * <p>
 * A provider either owns its storage, opened from the installation folder on the first load and closed by {@link #close()}, or borrows an open
 * storage that its owner closes. The provider may be shared by loader threads: the loads are synchronized, except the texture sheet loads,
 * which run in parallel on the thread-safe storage. Imported objects are kept by key and returned again, except texture sheets (their blocks
 * are uploaded once and dropped).
 */
public final class ScrResourceProvider implements ResourceProvider, AutoCloseable {
    private static final @NotNull String UNIT_FOLDER = "unit/";
    private static final @NotNull String TILESET_FOLDER = "tileset/";
    private static final @NotNull String FONT_FOLDER = "font/";
    private static final @NotNull String IMAGES_DAT = "arr/images.dat";
    private static final @NotNull String IMAGES_TBL = "arr/images.tbl";
    /**
     * The segments of a texture sheet key after its prefix: quality, skin and image.
     */
    private static final int TEXTURE_KEY_SEGMENTS = 3;
    /**
     * The segments of a skin key after its prefix: quality and skin.
     */
    private static final int SKIN_KEY_SEGMENTS = 2;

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
     * Creates a {@link ScrResourceProvider} instance that opens and owns the storage of an installation on the first load.
     *
     * @param installDirectory the StarCraft: Remastered installation folder
     * @return the created {@link ScrResourceProvider} instance
     */
    public static @NotNull ScrResourceProvider open(@NotNull Path installDirectory) {
        return new ScrResourceProvider(installDirectory, null);
    }

    /**
     * Creates a {@link ScrResourceProvider} instance on a borrowed open storage.
     *
     * @param storage the open storage; its owner closes it after the provider
     * @return the created {@link ScrResourceProvider} instance
     */
    public static @NotNull ScrResourceProvider borrow(@NotNull CascStorage storage) {
        return new ScrResourceProvider(null, storage);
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
     * @return the {@code images.dat} entry the key names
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


    private final @Nullable Path installDirectory;
    private @Nullable CascStorage storage;

    private @Nullable ScrImageTypeView imageTypes;
    private @Nullable TblFile imageNames;
    private @NotNull ScrAddedGraphics addedGraphics;

    private final @NotNull Map<@NotNull ResourceType<?>, @NotNull KeyLoader<?>> loaders;

    private final @NotNull Map<ResourceKey, SpriteSheet> spriteSheets;
    private final @NotNull Map<ResourceKey, Palette> palettes;
    private final @NotNull Map<ResourceKey, TileGraphics> tileGraphics;
    private final @NotNull Map<ResourceKey, StringTable> stringTables;
    private final @NotNull Map<ResourceKey, FontFace> fonts;
    private final @NotNull Map<ResourceKey, RawFile> files;
    private final @NotNull Map<ResourceKey, ScrSkin> skins;

    private ScrResourceProvider(@Nullable Path installDirectory, @Nullable CascStorage storage) {
        this.installDirectory = installDirectory;
        this.storage          = storage;

        this.imageTypes    = null;
        this.imageNames    = null;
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
     * Returns the CASC storage, opening it first when the provider owns it and has not opened it yet. Content the engine
     * model does not cover yet (sounds, videos, DAT tables) is read from it directly.
     *
     * @return the open storage
     * @throws IOException if the storage cannot be opened
     */
    public synchronized @NotNull CascStorage getStorage() throws IOException {
        CascStorage opened = this.storage;

        if (opened == null) {
            Path directory = this.installDirectory;

            if (directory == null) {
                throw Exceptions.newIllegalStateException("The provider has no storage.");
            }

            opened       = CascStorage.open(directory);
            this.storage = opened;
        }

        return opened;
    }

    /**
     * @return the added graphics whose images the provider loads; without a game, a registration without entries
     */
    public synchronized @NotNull ScrAddedGraphics getAddedGraphics() {
        return this.addedGraphics;
    }

    /**
     * Sets the added graphics of the game whose images the provider loads: an image key ({@link ScrResourceKeys#ofImage}) or texture key
     * ({@link ScrResourceKeys#ofTexture}) of an added image reads the SD GRP or the ANIM file of the quality from the mod files
     * ({@link org.fogofwarlabs.sc4j.scr.data.resource.ScrModGraphics}), or the base image's installed frames when the mod gives none.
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
     * Loads a sprite sheet: an image ({@link ScrResourceKeys#ofImage}, its SD GRP), a GRP file or an indexed PCX picture.
     *
     * @param key the key of the sprite sheet
     * @return the sprite sheet
     * @throws ResourceNotFoundException if the key has another prefix, names no image or no file of the storage
     * @throws IOException               if the sprite sheet cannot be read
     */
    private synchronized @NotNull SpriteSheet loadSpriteSheet(@NotNull ResourceKey key) throws IOException {
        SpriteSheet sheet = this.spriteSheets.get(key);

        if (sheet != null) {
            return sheet;
        }

        String name = key.getName();

        if (name.startsWith(ScrResourceKeys.IMAGE_PREFIX) && this.addedGraphics.containsImage(parseImageId(key))) {
            ScrAddedImage added = this.addedGraphics.getImage(parseImageId(key));

            sheet = added.getGraphics() == null
                    ? this.loadSpriteSheet(ScrResourceKeys.ofImage(added.getBaseImage()))
                    : added.getGraphics().loadSheet();
        } else if (name.startsWith(ScrResourceKeys.IMAGE_PREFIX)) {
            String path = this.findImagePath(key);

            try {
                sheet = this.loadSpriteSheet(ScrResourceKeys.ofGrp(path));
            } catch (IllegalArgumentException exception) {
                throw Exceptions.newIOException(exception, "Image {0} names an invalid GRP path: {1}", key, path);
            }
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
        String path = skin.findAnimationPath(this.getStorage(), imageId);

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

        skin = ScrSkin.create(this.getStorage(), quality, toSkinName(segments[1]));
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
     * Loads a raw file: an interface file of {@code SD/rez} ({@link ScrResourceKeys#ofDialog}), whose location ends with
     * {@value ScrDialogFormat#FILE_SUFFIX}, so a dialog format registry reads it with the SC:R dialog format ({@link ScrDialogFormat}), which
     * applies the running mod's overlay.
     *
     * @param key the key of the file
     * @return the file
     * @throws ResourceNotFoundException if the key is not a dialog key or names no interface file of the storage
     * @throws IOException               if the file cannot be read
     */
    private synchronized @NotNull RawFile loadFile(@NotNull ResourceKey key) throws IOException {
        RawFile file = this.files.get(key);

        if (file == null) {
            String path = ScrDialogImportUtils.getPath(getPath(key, ScrResourceKeys.DIALOG_PREFIX, ResourceTypes.FILE));

            file = new RawFile(path, this.createFiles(ResourceTypes.FILE, key).read(path));
            this.files.put(key, file);
        }

        return file;
    }

    /**
     * Finds the GRP path of an image key: the {@code images.tbl} string of the image's {@code images.dat} GRP reference
     * below {@code unit/}.
     *
     * @param key the image key
     * @return the CASC path of the image's GRP
     * @throws ResourceNotFoundException if the key names no image or the image no string
     * @throws IOException               if {@code images.dat} or {@code images.tbl} cannot be read
     */
    private @NotNull String findImagePath(@NotNull ResourceKey key) throws IOException {
        int imageId = parseImageId(key);

        ScrImageTypeView types = this.imageTypes;
        TblFile names = this.imageNames;

        if (types == null || names == null) {
            CascStorage opened = this.getStorage();

            types           = ImagesDat.createTypeTable(opened.readParsed(IMAGES_DAT, DatTable.class, ImagesDat.createSchema()::parse));
            names           = opened.readParsed(IMAGES_TBL, TblFile.class, TblFile::parse);
            this.imageTypes = types;
            this.imageNames = names;
        }

        if (imageId < 0 || imageId >= types.getCount()) {
            throw ResourceNotFoundException.create(ResourceTypes.SPRITE_SHEET, key);
        }

        int stringIndex = types.getGraphicsFile(imageId) - 1;

        if (stringIndex < 0 || stringIndex >= names.getStringCount()) {
            throw ResourceNotFoundException.create(ResourceTypes.SPRITE_SHEET, key);
        }

        return UNIT_FOLDER + names.getString(stringIndex).replace('\\', '/');
    }

    private @NotNull ResourceFiles createFiles(@NotNull ResourceType<?> type, @NotNull ResourceKey key) throws IOException {
        return new KeyFiles(this.getStorage(), type, key);
    }


    /**
     * Closes the storage when the provider owns and opened it; a borrowed storage stays open.
     */
    @Override
    public synchronized void close() {
        CascStorage opened = this.storage;

        if (opened != null && this.installDirectory != null) {
            this.storage = null;
            opened.close();
        }
    }
}

package org.fogofwarlabs.sc4j.scr.game.sprite;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.animation.AnimationLibrary;
import org.fogofwarlabs.sc4j.engine.animation.system.VisualColumns;
import org.fogofwarlabs.sc4j.engine.animation.system.VisualState;
import org.fogofwarlabs.sc4j.engine.column.ColumnKey;
import org.fogofwarlabs.sc4j.engine.column.ColumnReset;
import org.fogofwarlabs.sc4j.engine.content.registry.ContentDefinition;
import org.fogofwarlabs.sc4j.engine.content.type.TypeRegistry;
import org.fogofwarlabs.sc4j.engine.content.type.VisualType;
import org.fogofwarlabs.sc4j.engine.entity.EntityKind;
import org.fogofwarlabs.sc4j.engine.entity.EntityFactory;
import org.fogofwarlabs.sc4j.engine.entity.pool.EntityAllocator;
import org.fogofwarlabs.sc4j.engine.entity.pool.EntityPool;
import org.fogofwarlabs.sc4j.engine.entity.pool.PoolGrowth;
import org.fogofwarlabs.sc4j.engine.entity.pool.SlotList;
import org.fogofwarlabs.sc4j.engine.entity.pool.SlotPolicy;
import org.fogofwarlabs.sc4j.engine.game.system.ColumnRegistrar;
import org.fogofwarlabs.sc4j.scr.content.ScrImages;
import org.fogofwarlabs.sc4j.scr.game.sprite.script.IscriptRunner;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;

/**
 * Tracks persistent image storage identity, free-list order and recycling.
 * <p>
 * The images are the slots of an engine image pool ({@link SpriteImage#KIND}, {@link SpriteImagePoolLayout}): the game's pool, or a pool of its
 * own outside an engine game (the selection circles and health bars, {@link SelectionImages}). Its slot policy keeps the native free list in the
 * pool's links ({@link ImageSlotPolicy}); an allocation commits the free head, a recycled image is freed through the allocator, and the EUD
 * emulation's free-list commit grows the pool ({@link #expandFreeList}). The pool is created before its slots, because its images name it: it is
 * bound to the allocator of its slots ({@link #bind}) and then grows to its capacity ({@link #establishCapacity}). Every slot a growth adds starts
 * with a cleared script state.
 * <p>
 * The visual type and the iscript state of the images are the engine {@link VisualState} of the pool ({@link #getVisualState()}), over the visual
 * columns of the image kind ({@link #getVisualColumns()}): one call stack entry, kept on reallocation ({@link ColumnReset#KEEP}), as a native
 * image slot keeps its values until it is initialized. The visual types are the {@code images.dat} entries in their native order
 * ({@link ScrImages}), the same for every pool, inside an engine game or not. The game's iscript interpreter ({@link IscriptRunner}) runs the
 * state raw, with WORD offsets of {@code iscript.bin} as positions; the state has no animation library.
 * <p>
 * Every allocation advances the generation of its slot ({@link #getGeneration(int)}), which tells apart the images that reuse a slot. No
 * simulation rule reads the generations; the SC:R state hash and saved games leave them out, the engine pool hashes and snapshots them.
 * <p>
 * Capacity must be supplied from established runtime state. This pool does not initialize the original graphics tables, viewport, sprite pool or
 * world schedule.
 */
public final class SpriteImagePool {
    /**
     * The entity index of the first image: the native table index.
     */
    static final int INDEX_BASE = 0;
    /**
     * The visual columns of the image kind: one call stack entry, the return address, kept when a slot is allocated again.
     */
    private static final @NotNull VisualColumns VISUAL_COLUMNS = new VisualColumns(IscriptRunner.CALL_STACK_CAPACITY, ColumnReset.KEEP);
    /**
     * The keys of the visual columns, the columns of an image pool outside an engine game.
     */
    private static final @NotNull List<@NotNull ColumnKey<?>> VISUAL_COLUMN_KEYS = collectVisualColumnKeys();
    /**
     * The name of the visual type registry of the visual state.
     */
    private static final @NotNull String VISUAL_TYPE_REGISTRY_NAME = "images";
    /**
     * The visual types of the visual state: the {@code images.dat} entries in their native order, so the registry index of a type is its entry.
     */
    private static final @NotNull TypeRegistry<VisualType> VISUAL_TYPES = createVisualTypes();

    /**
     * The slots of a pool on its engine allocator: the allocator, the read view of its pool and its free list.
     */
    private static final class Slots {
        private final @NotNull EntityAllocator<SpriteImage> allocator;
        private final @NotNull EntityPool<SpriteImage> pool;
        /**
         * The free list of the pool, by slot position (image index {@code + 1}).
         */
        private final @NotNull SlotList freeSlots;

        /**
         * Creates a {@link Slots} instance over an allocator.
         *
         * @param allocator the allocator of the pool
         * @param freeSlots the free list of the pool, kept by the pool's slot policy
         */
        private Slots(@NotNull EntityAllocator<SpriteImage> allocator, @NotNull SlotList freeSlots) {
            this.allocator = allocator;
            this.pool      = allocator.getPool();
            this.freeSlots = freeSlots;
        }
    }

    /**
     * Returns the visual columns of the image kind, which a game declares for its image kind.
     *
     * @return the visual columns
     */
    public static @NotNull VisualColumns getVisualColumns() {
        return VISUAL_COLUMNS;
    }

    /**
     * Collects the keys of the visual columns as the image kind declares them.
     *
     * @return the keys, in declaration order
     */
    private static @NotNull List<@NotNull ColumnKey<?>> collectVisualColumnKeys() {
        List<ColumnKey<?>> keys = new ArrayList<>();

        VISUAL_COLUMNS.declare(new ColumnRegistrar() {
            @Override
            public @NotNull ContentDefinition getContentDefinition() {
                throw Exceptions.newUnsupportedOperationException("The visual columns of an image pool depend on no content.");
            }

            @Override
            public boolean hasKind(@NotNull EntityKind<?> kind) {
                return kind == SpriteImage.KIND;
            }

            @Override
            public void addColumn(@NotNull EntityKind<?> kind, @NotNull ColumnKey<?> key) {
                keys.add(key);
            }
        }, SpriteImage.KIND);

        return List.copyOf(keys);
    }

    /**
     * Creates the frozen registry of the {@code images.dat} entries in their native order.
     *
     * @return the created {@link TypeRegistry} instance
     */
    private static @NotNull TypeRegistry<VisualType> createVisualTypes() {
        TypeRegistry<VisualType> types = new TypeRegistry<>(VISUAL_TYPE_REGISTRY_NAME);

        for (VisualType type : ScrImages.getTypes()) {
            types.register(type);
        }

        types.freeze();

        return types;
    }

    private final @NotNull ImageSlotPolicy slotPolicy;

    private @Nullable Slots slots;
    private @Nullable VisualState visualState;

    /**
     * Creates a {@link SpriteImagePool} instance outside an engine game, over a pool of its own, with zeroed image storage.
     * <p>
     * The insertion loop preserves slot {@code 0} and inserts subsequent slots after it, producing {@code 0, capacity - 1, ..., 1}.
     *
     * @param capacity the explicitly established positive runtime capacity
     * @throws IllegalArgumentException if the capacity is not positive
     */
    public SpriteImagePool(int capacity) {
        this();

        this.bind(new EntityAllocator<>(0, INDEX_BASE, this.createFactory(), this.slotPolicy, PoolGrowth.ON_REQUEST, VISUAL_COLUMN_KEYS));
        this.establishCapacity(capacity);
    }

    /**
     * Creates a {@link SpriteImagePool} instance for an engine image pool that does not exist yet: the pool's factory ({@link #createFactory()})
     * and slot policy ({@link #getSlotPolicy()}) create its slots, then the pool is bound to its allocator ({@link #bind}).
     */
    SpriteImagePool() {
        this.slotPolicy = new ImageSlotPolicy();

        this.slots       = null;
        this.visualState = null;
    }

    /**
     * Returns the visual type and the iscript state of every slot: the visual state of the pool.
     *
     * @return the visual state
     * @throws IllegalStateException if the pool is not bound to its slots yet
     */
    public @NotNull VisualState getVisualState() {
        VisualState state = this.visualState;

        if (state == null) {
            throw Exceptions.newIllegalStateException("The image pool is not bound to its slots yet.");
        }

        return state;
    }

    /**
     * @return the pool capacity, including the entries {@link #expandFreeList(int)} appended
     */
    public int getCapacity() {
        return this.requireSlots().pool.getCapacity();
    }

    /**
     * @return the allocated slot count
     */
    public int getAllocatedCount() {
        return this.requireSlots().pool.getAllocatedCount();
    }

    /**
     * @return the next allocation index, or {@code -1} when exhausted
     */
    public int getFirstFreeIndex() {
        return this.requireSlots().freeSlots.getFirst() - 1;
    }

    /**
     * @param poolIndex the zero-based storage index
     * @return the persistent image object at that index, including retained recycled fields
     */
    public @NotNull SpriteImage getImage(int poolIndex) {
        return this.requireSlots().pool.get(poolIndex);
    }

    /**
     * @param poolIndex the zero-based storage index
     * @return {@code true} if the slot is allocated, {@code false} otherwise
     */
    public boolean isAllocated(int poolIndex) {
        return this.requireSlots().pool.isAllocated(poolIndex);
    }

    /**
     * @param poolIndex the zero-based storage index
     * @return the number of allocations of the slot, {@code 0} if the slot was never allocated or holds a saved game's image
     */
    public int getGeneration(int poolIndex) {
        return this.requireSlots().pool.getGeneration(poolIndex);
    }

    /**
     * @param poolIndex the zero-based storage index
     * @return the following free index, or {@code -1} at the end
     */
    public int getNextFreeIndex(int poolIndex) {
        return this.requireSlots().freeSlots.getNext(poolIndex + 1) - 1;
    }

    /**
     * @return the native slot policy of this pool, which keeps the free list of the pool it initializes
     */
    @NotNull SlotPolicy getSlotPolicy() {
        return this.slotPolicy;
    }


    /**
     * Replaces the free list with {@code count + 1} fresh zeroed entries appended to the pool, as the EUD emulation's free-list commit does when a
     * map writes the classic free-list head: the pool grows by these entries, the first one becomes the head, then each further entry is inserted
     * after the head, giving {@code new[0], new[count], ..., new[1]} ({@link ImageSlotPolicy#append}). Previously free entries leave the free
     * list; allocated entries return to the new list when freed.
     *
     * @param count the length of the classic chain the map built
     * @return the pool index of {@code new[0]}
     */
    public int expandFreeList(int count) {
        Slots bound = this.requireSlots();
        int first = bound.pool.getCapacity();

        this.grow(bound, first + count + 1);

        return first;
    }

    /**
     * Zeroes every slot before a saved game's images are read into it, as the image pool reader clears the whole array first: no slot is allocated
     * and the free list is empty until {@link #rebuildFreeList}.
     */
    public void clear() {
        Slots bound = this.requireSlots();
        int capacity = bound.pool.getCapacity();

        for (int poolIndex = 0; poolIndex < capacity; poolIndex++) {
            bound.pool.get(poolIndex).clearStorage();
        }

        bound.allocator.clear();
    }

    /**
     * Marks a slot that a saved game's image was read into as allocated.
     *
     * @param poolIndex the zero-based storage index
     * @throws IllegalStateException if the slot is already allocated
     */
    public void markLoaded(int poolIndex) {
        Slots bound = this.requireSlots();

        if (bound.pool.isAllocated(poolIndex)) {
            throw Exceptions.newIllegalStateException("The saved image slot {0} is loaded twice.", poolIndex);
        }

        bound.allocator.restoreAllocated(poolIndex);
    }

    /**
     * Links the slots without graphics into the free list after a saved game's images were read, as the image pool reader does: the first such slot
     * is the head, and every later one is linked after the one before it, so the free list runs in ascending slot order.
     */
    public void rebuildFreeList() {
        Slots bound = this.requireSlots();
        int capacity = bound.pool.getCapacity();
        int lastFree = SlotList.NONE;

        for (int poolIndex = 0; poolIndex < capacity; poolIndex++) {
            if (bound.pool.get(poolIndex).hasGraphics()) {
                continue;
            }

            int slot = poolIndex + 1;

            if (lastFree == SlotList.NONE) {
                bound.freeSlots.setFirst(slot);
            } else {
                bound.freeSlots.setNext(lastFree, slot);
            }

            lastFree = slot;
        }
    }

    /**
     * Removes the free head before image initialization ({@link ImageSlotPolicy#unlink}).
     *
     * @return the retained image storage, or {@code null} when exhausted
     */
    public @Nullable SpriteImage allocate() {
        return this.requireSlots().allocator.allocate();
    }

    /**
     * Returns image storage after its sprite-list unlink ({@link ImageSlotPolicy#release}).
     * <p>
     * The insertion preserves the existing free head. Other image fields and the sprite's main-image pointer remain intact; later allocation reuses
     * this object.
     *
     * @param image the image already unlinked from its sprite list
     * @throws IllegalStateException if the image does not identify allocated storage in this pool
     */
    public void recycle(@NotNull SpriteImage image) {
        Slots bound = this.requireSlots();

        if (!bound.pool.contains(image) || !bound.pool.isAllocated(image.getIndex())) {
            throw Exceptions.newIllegalStateException("The image is not allocated in this native pool.");
        }

        image.setGraphics(null);

        bound.allocator.free(image);
    }

    /**
     * Creates an {@link EntityFactory} instance of the images of the pool's slots, each an image of this pool.
     *
     * @return the created {@link EntityFactory} instance
     */
    @NotNull EntityFactory<SpriteImage> createFactory() {
        return index -> new SpriteImage(this, index);
    }

    /**
     * Binds this pool to the allocator of its slots, created with this pool's factory and slot policy and holding the visual columns
     * ({@link #getVisualColumns()}): the visual state is created over them.
     *
     * @param allocator the allocator of the pool
     * @throws IllegalStateException    if the pool is already bound
     * @throws IllegalArgumentException if the pool lacks a visual column
     */
    void bind(@NotNull EntityAllocator<SpriteImage> allocator) {
        if (this.slots != null) {
            throw Exceptions.newIllegalStateException("The image pool is already bound to its slots.");
        }

        EntityPool<SpriteImage> pool = allocator.getPool();

        this.slots       = new Slots(allocator, this.slotPolicy.getLinks());
        this.visualState = new VisualState(pool, VISUAL_TYPES, AnimationLibrary.EMPTY, VISUAL_COLUMNS);
    }

    /**
     * Grows the empty slots of a bound pool to its native capacity in the retained free-list order: slot {@code 0} heads the free list
     * {@code 0, capacity - 1, ..., 1}.
     *
     * @param capacity the explicitly established positive runtime capacity
     * @throws IllegalArgumentException if the capacity is not positive
     * @throws IllegalStateException    if the pool is not bound or already has slots
     */
    void establishCapacity(int capacity) {
        if (capacity <= 0) {
            throw Exceptions.newIllegalArgumentException("Native image pool capacity must be positive.");
        }

        Slots bound = this.requireSlots();

        if (bound.pool.getCapacity() != 0) {
            throw Exceptions.newIllegalStateException("The native image capacity is established once.");
        }

        this.grow(bound, capacity);
    }

    /**
     * Returns the slots of a bound pool.
     *
     * @return the slots
     * @throws IllegalStateException if the pool is not bound to its slots yet
     */
    private @NotNull Slots requireSlots() {
        Slots bound = this.slots;

        if (bound == null) {
            throw Exceptions.newIllegalStateException("The image pool is not bound to its slots yet.");
        }

        return bound;
    }

    /**
     * Grows the slots of a bound pool to a capacity and clears the script state of every added slot, whose visual columns hold the defaults of the
     * engine columns.
     *
     * @param bound    the slots of the pool
     * @param capacity the capacity after the growth, above the current one
     */
    private void grow(@NotNull Slots bound, int capacity) {
        int previousCapacity = bound.pool.getCapacity();

        bound.allocator.grow(capacity);

        for (int poolIndex = previousCapacity; poolIndex < capacity; poolIndex++) {
            bound.pool.get(poolIndex).clearScriptState();
        }
    }
}

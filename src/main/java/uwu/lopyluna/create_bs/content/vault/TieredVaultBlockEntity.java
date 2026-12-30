package uwu.lopyluna.create_bs.content.vault;

import com.simibubi.create.api.connectivity.ConnectivityHandler;
import com.simibubi.create.foundation.blockEntity.IMultiBlockEntityContainer;
import com.simibubi.create.foundation.blockEntity.SmartBlockEntity;
import com.simibubi.create.foundation.blockEntity.behaviour.BlockEntityBehaviour;
import com.simibubi.create.foundation.blockEntity.behaviour.inventory.VersionedInventoryWrapper;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.items.IItemHandler;
import net.neoforged.neoforge.items.IItemHandlerModifiable;
import net.neoforged.neoforge.items.ItemStackHandler;
import net.neoforged.neoforge.items.wrapper.CombinedInvWrapper;
import org.jetbrains.annotations.Nullable;
import uwu.lopyluna.create_bs.content.TierMaterials;

import java.util.List;
import java.util.Objects;

public class TieredVaultBlockEntity extends SmartBlockEntity implements IMultiBlockEntityContainer.Inventory {

    protected IItemHandler itemHandlerCache;

    protected ItemStackHandler inventory;
    protected BlockPos controller;
    protected BlockPos lastKnownPos;
    protected boolean updateConnectivity;
    protected int radius;
    protected int length;
    private static final int SYNC_INTERVAL = 5;
    private boolean comparatorPending;
    private boolean syncPending;
    private boolean retryCapability;
    private TieredVaultBlockEntity[] cachedParts;
    protected final TierMaterials tierMaterials;

    public TieredVaultBlockEntity(BlockEntityType<?> type, BlockPos pos, BlockState state, TierMaterials tierMaterials) {
        super(type, pos, state);
        this.tierMaterials = tierMaterials;

        inventory = new ItemStackHandler(tierMaterials.capacity) {
            @Override
            protected void onContentsChanged(int slot) {
                super.onContentsChanged(slot);
                if (level == null || level.isClientSide()) return;
                // Mark the actual storage chunk dirty without a redstone update per slot.
                level.blockEntityChanged(worldPosition);
                TieredVaultBlockEntity owner = getControllerBE();
                if (owner != null) owner.comparatorPending = true;
                syncPending = true;
            }
        };

        itemHandlerCache = null;
        radius = 1;
        length = 1;
    }

    @Override
    public void addBehaviours(List<BlockEntityBehaviour> behaviours) {
    }

    protected void updateConnectivity() {
        updateConnectivity = false;
        if (level == null || level.isClientSide()) return;
        if (!isController()) return;
        ConnectivityHandler.formMulti(this);
    }

    private void updateComparators() {
        if (level == null || !isController()) return;
        boolean alongZ = getBlockState().getValue(TieredVaultBlock.HORIZONTAL_AXIS) == Direction.Axis.Z;
        int sizeX = alongZ ? radius : length;
        int sizeZ = alongZ ? length : radius;
        var block = getBlockState().getBlock();
        for (int y = 0; y < radius; y++) {
            for (int z = 0; z < sizeZ; z++) {
                for (int x = 0; x < sizeX; x++) {
                    BlockPos pos = worldPosition.offset(x, y, z);
                    if (level.hasChunkAt(pos)) level.updateNeighbourForOutputSignal(pos, block);
                }
            }
        }
    }

    @Override
    public void tick() {
        super.tick();

        if (lastKnownPos == null) {
            lastKnownPos = getBlockPos();
        } else if (!lastKnownPos.equals(worldPosition)) {
            onPositionChanged();
            return;
        }

        if (updateConnectivity) {
            updateConnectivity();
        }
        if (level == null || level.isClientSide() || isRemoved()) return;
        if (comparatorPending) {
            comparatorPending = false;
            updateComparators();
        }
        long phase = level.getGameTime() + worldPosition.hashCode();
        if (syncPending && phase % SYNC_INTERVAL == 0) {
            syncPending = false;
            sendData();
        }
        // Providers can cache a null result. Let them retry after a chunk reload.
        if (retryCapability && phase % 20 == 0) {
            retryCapability = false;
            invalidateCapabilities();
        }
    }

    @Override
    public BlockPos getLastKnownPos() {
        return lastKnownPos;
    }

    @Override
    public boolean isController() {
        return controller == null || worldPosition.equals(controller);
    }

    private void onPositionChanged() {
        removeController(true);
        lastKnownPos = worldPosition;
    }

    @Override
    @SuppressWarnings("unchecked")
    public TieredVaultBlockEntity getControllerBE() {
        if (isController()) return this;
        if (level == null || !level.hasChunkAt(controller)) return null;
        BlockEntity blockEntity = level.getBlockEntity(controller);
        if (blockEntity instanceof TieredVaultBlockEntity vault && vault.tierMaterials == tierMaterials
                && !vault.isRemoved() && vault.isController()) return vault;
        return null;
    }

    public void removeController(boolean keepContents) {
        if (level == null || level.isClientSide()) return;

        updateConnectivity = true;
        controller = null;
        radius = 1;
        length = 1;

        BlockState state = getBlockState();
        if (TieredVaultBlock.isVault(state, tierMaterials)) {
            state = state.setValue(TieredVaultBlock.LARGE, false);
            level.setBlock(worldPosition, state, 22);
        }

        clearInventoryCache();
        comparatorPending = isController();
        setChanged();
        sendData();
    }

    @Override
    public void setController(BlockPos controller) {
        if (level == null || (level.isClientSide && !isVirtual())) return;
        if (controller.equals(this.controller)) return;

        this.controller = controller;
        clearInventoryCache();
        comparatorPending = isController();
        setChanged();
        sendData();
    }

    @Override
    public BlockPos getController() {
        return isController() ? worldPosition : controller;
    }

    @Override
    protected void read(CompoundTag compound, HolderLookup.Provider registries, boolean clientPacket) {
        super.read(compound, registries, clientPacket);

        BlockPos controllerBefore = controller;
        int prevSize = radius;
        int prevLength = length;

        updateConnectivity = compound.contains("Uninitialized");
        controller = null;
        lastKnownPos = null;

        if (compound.contains("LastKnownPos")) {
            lastKnownPos = NbtUtils.readBlockPos(compound, "LastKnownPos").orElse(null);
        }
        if (compound.contains("Controller")) {
            controller = NbtUtils.readBlockPos(compound, "Controller").orElse(null);
        }

        if (isController()) {
            radius = Math.max(1, compound.getInt("Size"));
            length = Math.max(1, compound.getInt("Length"));
        }

        if (compound.contains("Inventory")) {
            inventory.deserializeNBT(registries, compound.getCompound("Inventory"));
        }

        if (cachedParts != null) clearInventoryCache();

        if (!clientPacket) return;

        boolean changeOfController = !Objects.equals(controllerBefore, controller);
        if (level != null && (changeOfController || prevSize != radius || prevLength != length)) {
            level.setBlocksDirty(getBlockPos(), Blocks.AIR.defaultBlockState(), getBlockState());
        }
    }

    @Override
    protected void write(CompoundTag compound, HolderLookup.Provider registries, boolean clientPacket) {
        if (updateConnectivity) {
            compound.putBoolean("Uninitialized", true);
        }
        if (lastKnownPos != null) {
            compound.put("LastKnownPos", NbtUtils.writeBlockPos(lastKnownPos));
        }
        if (!isController() && controller != null) {
            compound.put("Controller", NbtUtils.writeBlockPos(controller));
        }
        if (isController()) {
            compound.putInt("Size", radius);
            compound.putInt("Length", length);
        }

        super.write(compound, registries, clientPacket);
        compound.put("Inventory", inventory.serializeNBT(registries));

        if (!clientPacket) {
            compound.putString("StorageType", "CombinedInv");
        }
    }

    public ItemStackHandler getInventoryOfBlock() {
        return inventory;
    }

    public void applyInventoryToBlock(ItemStackHandler handler) {
        for (int i = 0; i < inventory.getSlots(); i++) {
            inventory.setStackInSlot(i, i < handler.getSlots() ? handler.getStackInSlot(i) : ItemStack.EMPTY);
        }
        clearInventoryCache();
    }

    // Every member shares one handler. Detach the entire group before notifying listeners.
    private void clearInventoryCache() {
        TieredVaultBlockEntity[] parts = cachedParts;
        if (parts == null) {
            if (level != null) invalidateCapabilities();
            return;
        }
        for (var part : parts) {
            part.itemHandlerCache = null;
            part.cachedParts = null;
        }
        for (var part : parts) {
            if (part.level != null) part.invalidateCapabilities();
        }
    }

    @Override
    public void invalidate() {
        clearInventoryCache();
        super.invalidate();
    }

    @Override
    public void onChunkUnloaded() {
        super.onChunkUnloaded();
        clearInventoryCache();
    }

    public @Nullable IItemHandler getItemHandler(@Nullable Direction side) {
        if (level == null || isRemoved() || isChunkUnloaded()) return null;
        if (itemHandlerCache == null) {
            TieredVaultBlockEntity owner = getControllerBE();
            if (owner != null && owner.itemHandlerCache == null) owner.buildInventoryCache();
        }
        retryCapability = itemHandlerCache == null;
        return itemHandlerCache;
    }

    private void buildInventoryCache() {
        if (level == null || !isController() || isChunkUnloaded()) return;
        boolean alongZ = TieredVaultBlock.getVaultBlockAxis(getBlockState(), tierMaterials) == Direction.Axis.Z;
        int count = length * radius * radius;
        if (count <= 0) return;
        var parts = new TieredVaultBlockEntity[count];
        var handlers = new IItemHandlerModifiable[count];
        int index = 0;
        // Preserve the original slot ordering for automation and contraptions.
        for (int i = 0; i < length; i++) {
            for (int j = 0; j < radius; j++) {
                for (int k = 0; k < radius; k++) {
                    BlockPos pos = alongZ ? worldPosition.offset(j, k, i) : worldPosition.offset(i, j, k);
                    if (!level.hasChunkAt(pos)) return;
                    if (!(level.getBlockEntity(pos) instanceof TieredVaultBlockEntity part)
                            || part.isRemoved() || part.isChunkUnloaded() || part.tierMaterials != tierMaterials
                            || !worldPosition.equals(part.getController())) return;
                    parts[index] = part;
                    handlers[index++] = part.inventory;
                }
            }
        }
        var combined = new VersionedInventoryWrapper(new CombinedInvWrapper(handlers));
        for (var part : parts) {
            part.cachedParts = parts;
            part.itemHandlerCache = combined;
        }
    }

    public static int getMaxLength(int radius, TierMaterials tier) {
        return radius * tier.multiplierLength;
    }

    @Override
    public void preventConnectivityUpdate() {
        updateConnectivity = false;
    }

    @Override
    public void notifyMultiUpdated() {
        BlockState state = getBlockState();
        if (level != null && TieredVaultBlock.isVault(state, tierMaterials)) {
            level.setBlock(getBlockPos(), state.setValue(TieredVaultBlock.LARGE, radius > 2), 6);
        }
        clearInventoryCache();
        comparatorPending = isController();
        setChanged();
    }

    @Override
    public Direction.Axis getMainConnectionAxis() {
        return getMainAxisOf(this);
    }

    @Override
    public int getMaxLength(Direction.Axis longAxis, int width) {
        if (longAxis == Direction.Axis.Y) return getMaxWidth();
        return getMaxLength(width, tierMaterials);
    }

    @Override
    public int getMaxWidth() {
        return 3;
    }

    @Override
    public int getHeight() {
        return length;
    }

    @Override
    public int getWidth() {
        return radius;
    }

    @Override
    public void setHeight(int height) {
        this.length = height;
    }

    @Override
    public void setWidth(int width) {
        this.radius = width;
    }

    @Override
    public boolean hasInventory() {
        return true;
    }
}

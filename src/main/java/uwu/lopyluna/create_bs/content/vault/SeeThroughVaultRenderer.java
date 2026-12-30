package uwu.lopyluna.create_bs.content.vault;

import com.mojang.blaze3d.vertex.PoseStack;
import com.simibubi.create.foundation.blockEntity.renderer.SmartBlockEntityRenderer;
import net.createmod.catnip.animation.AnimationTickHolder;
import net.createmod.catnip.math.VecHelper;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.core.BlockPos;
import net.minecraft.util.RandomSource;
import dev.engine_room.flywheel.lib.transform.TransformStack;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;

public class SeeThroughVaultRenderer extends SmartBlockEntityRenderer<TieredVaultBlockEntity> {
    private static final int MAX_ITEMS = 8;
    private static final int RENDER_DISTANCE = 32;
    private static final Vec3[] OFFSETS = createOffsets();

    private static Vec3[] createOffsets() {
        RandomSource random = RandomSource.create(34721L);
        Vec3[] offsets = new Vec3[128];
        for (int i = 0; i < offsets.length; i++) {
            offsets[i] = VecHelper.offsetRandomly(Vec3.ZERO, random, 0.35f);
        }
        return offsets;
    }

    public SeeThroughVaultRenderer(BlockEntityRendererProvider.Context context) {
        super(context);
    }

    @Override
    protected void renderSafe(TieredVaultBlockEntity blockEntity, float partialTicks, PoseStack ms, MultiBufferSource buffer, int light, int overlay) {
        super.renderSafe(blockEntity, partialTicks, ms, buffer, light, overlay);

        BlockPos pos = blockEntity.getBlockPos();
        Vec3 camera = Minecraft.getInstance().gameRenderer.getMainCamera().getPosition();
        if (pos.distToCenterSqr(camera) > RENDER_DISTANCE * RENDER_DISTANCE) return;

        var inventory = blockEntity.getInventoryOfBlock();
        int shown = 0;
        for (int slot = 0; slot < inventory.getSlots() && shown < MAX_ITEMS; slot++) {
            ItemStack stack = inventory.getStackInSlot(slot);
            if (stack.isEmpty()) continue;
            renderItem(pos, ms, buffer, light, overlay, stack, shown++);
        }
    }

    protected void renderItem(BlockPos pos, PoseStack ms, MultiBufferSource buffer, int light, int overlay, ItemStack stack, int slot) {
        ms.pushPose();
        Minecraft mc = Minecraft.getInstance();
        Vec3 vec = OFFSETS[Math.floorMod(pos.hashCode() + slot, OFFSETS.length)];
        float time = AnimationTickHolder.getRenderTime() / 20;
        float angle = time % 360f;
        float timeOffset = (slot * 57.2958f) % 360f;
        float bob = (float) Math.sin((time + timeOffset) * Math.PI) * 0.05f;

        ms.translate(vec.x + 0.5, vec.y + 0.35 + bob, vec.z + 0.5);
        TransformStack.of(ms).rotateY(angle);
        TransformStack.of(ms).scale(0.75f);
        mc.getItemRenderer().renderStatic(stack, ItemDisplayContext.GROUND, light, overlay, ms, buffer, mc.level, 0);
        ms.popPose();
    }
}

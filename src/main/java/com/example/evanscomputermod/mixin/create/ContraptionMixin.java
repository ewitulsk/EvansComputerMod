package com.example.evanscomputermod.mixin.create;
//? if <=1.21.1 {
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate.StructureBlockInfo;
import com.example.evanscomputermod.block.TerminalBlockEntity;
import java.util.Map;
/** Native Create movement records a persistent transport token, consumed once on disassembly. */
@Pseudo
@Mixin(targets = "com.simibubi.create.content.contraptions.Contraption", remap = false)
public abstract class ContraptionMixin {
    @Shadow protected Map<BlockPos, StructureBlockInfo> blocks;
    @Shadow public BlockPos anchor;
    @Inject(method = "removeBlocksFromWorld", at = @At("HEAD"))
    private void portableMove(Level world, BlockPos offset, CallbackInfo callback) {
        if (world.isClientSide()) return;
        for (var block : blocks.values()) {
            if (block.nbt() == null) continue;
            if (!(world.getBlockEntity(block.pos().offset(anchor).offset(offset)) instanceof TerminalBlockEntity terminal)) continue;
            var snapshot = terminal.saveWithFullMetadata(world.registryAccess());
            for (String key : snapshot.getAllKeys()) if (!java.util.List.of("x", "y", "z").contains(key))
                block.nbt().put(key, snapshot.get(key).copy());
            block.nbt().putString("moveToken", terminal.beginContraptionMove());
        }
    }
}
//?}

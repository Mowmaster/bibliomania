package com.mowmaster.bibliomania.Compat.Curios;

import com.mowmaster.bibliomania.BibliomaniaReferences;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.geom.ModelLayers;
import net.minecraft.client.renderer.entity.state.HumanoidRenderState;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.ItemStack;
import top.theillusivec4.curios.api.SlotContext;
import top.theillusivec4.curios.api.client.ICurioRenderer;

// The Reading Glasses drawn on the head while worn in a Curios slot, just as they're drawn worn as a helmet: vanilla's
// helmet model (the armour head mesh, ModelLayers.PLAYER_ARMOR.head()) with the glasses' equipment texture.
// Curios' HumanoidRender does the drawing: it poses the model like the wearer (setupAnim) and draws it with the
// texture (and the enchantment glint when the glasses have one). Curios only draws a slot's item while that slot's eye
// button is on (or its cosmetic item), so hiding the slot hides the glasses too.
// Client only, and only loaded when Curios is (CuriosClient registers it).
public final class ReadingGlassesCurioRenderer implements ICurioRenderer.HumanoidRender
{
    // The same picture equipment/reading_glasses.json draws on a helmet (a player skin's head layout)
    private static final Identifier TEXTURE = Identifier.fromNamespaceAndPath(BibliomaniaReferences.MODID,
            "textures/entity/equipment/humanoid/reading_glasses.png");

    private final HumanoidModel<HumanoidRenderState> model;

    // Curios makes it once, when it builds its renderers (the entity renderers' reload), so the model is baked then
    public ReadingGlassesCurioRenderer()
    {
        model = new HumanoidModel<>(Minecraft.getInstance().getEntityModels().bakeLayer(ModelLayers.PLAYER_ARMOR.head()));
    }

    @Override
    public HumanoidModel<HumanoidRenderState> getModel(ItemStack stack, SlotContext slotContext)
    {
        return model;
    }

    @Override
    public Identifier getModelTexture(ItemStack stack, SlotContext slotContext)
    {
        return TEXTURE;
    }
}

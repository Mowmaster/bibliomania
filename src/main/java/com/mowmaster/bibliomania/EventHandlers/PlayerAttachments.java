package com.mowmaster.bibliomania.EventHandlers;

import com.mojang.serialization.Codec;
import com.mowmaster.bibliomania.BibliomaniaReferences;
import com.mowmaster.bibliomania.Blocks.Book.GraveMarker;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.attachment.AttachmentType;
import net.neoforged.neoforge.registries.DeferredRegister;
import net.neoforged.neoforge.registries.NeoForgeRegistries;

import java.util.Optional;
import java.util.function.Supplier;

// Data Bibliomania keeps on players. NeoForge data attachments: a value of any type stuck onto an entity (or block
// entity, chunk, level), saved with it when given a codec (serialize), and copied to the new player entity after
// death when copyOnDeath (respawning makes a new ServerPlayer). Read and write with player.getData(TYPE) /
// player.setData(TYPE, value).
public final class PlayerAttachments
{
    private PlayerAttachments() {}

    public static final DeferredRegister<AttachmentType<?>> ATTACHMENT_TYPES =
            DeferredRegister.create(NeoForgeRegistries.ATTACHMENT_TYPES, BibliomaniaReferences.MODID);

    // Whether this player has had their first-join Atlas (ServerConfig [atlas] giveOnFirstJoin)
    public static final Supplier<AttachmentType<Boolean>> GOT_ATLAS = ATTACHMENT_TYPES.register("got_atlas",
            () -> AttachmentType.builder(() -> false).serialize(Codec.BOOL.fieldOf("got_atlas")).copyOnDeath().build());

    // A free grave placed when this player died, whose Death Compass they get when they respawn (DeathBookHandler).
    // optionalFieldOf: saved only while there is one.
    public static final Supplier<AttachmentType<Optional<GraveMarker>>> PENDING_GRAVE = ATTACHMENT_TYPES.register("pending_grave",
            () -> AttachmentType.builder(Optional::<GraveMarker>empty).serialize(GraveMarker.CODEC.optionalFieldOf("pending_grave")).copyOnDeath().build());

    public static void register(IEventBus modEventBus)
    {
        ATTACHMENT_TYPES.register(modEventBus);
    }
}

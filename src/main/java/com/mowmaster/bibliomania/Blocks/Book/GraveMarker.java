package com.mowmaster.bibliomania.Blocks.Book;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import io.netty.buffer.ByteBuf;
import net.minecraft.core.GlobalPos;
import net.minecraft.core.UUIDUtil;
import net.minecraft.network.codec.StreamCodec;

import java.util.UUID;

// Where a free grave (Grave) is: its dimension and block (GlobalPos), and its id. On the Death Compass (data component
// bibliomania:grave) and on a dead player waiting to respawn (PlayerAttachments.PENDING_GRAVE).
public record GraveMarker(GlobalPos pos, UUID id)
{
    public static final Codec<GraveMarker> CODEC = RecordCodecBuilder.create(instance -> instance.group(
            GlobalPos.CODEC.fieldOf("pos").forGetter(GraveMarker::pos),
            UUIDUtil.CODEC.fieldOf("id").forGetter(GraveMarker::id)
    ).apply(instance, GraveMarker::new));

    // StreamCodec.composite: sends each field in turn, then builds the record from them
    public static final StreamCodec<ByteBuf, GraveMarker> STREAM_CODEC = StreamCodec.composite(
            GlobalPos.STREAM_CODEC, GraveMarker::pos,
            UUIDUtil.STREAM_CODEC, GraveMarker::id,
            GraveMarker::new);
}

package com.mowmaster.bibliomania.Compat.Curios;

import com.mowmaster.bibliomania.Items.ItemRegistry;
import top.theillusivec4.curios.api.client.ICurioRenderer;

// Curios on the client: how our items look worn in its slots. Only loaded when Curios is installed and only on clients:
// BibliomaniaClient's client setup calls install() behind ModList.get().isLoaded("curios").
public final class CuriosClient
{
    private CuriosClient() {}

    public static void install()
    {
        // A supplier: Curios makes the renderer itself later, when the entity renderers are built
        ICurioRenderer.register(ItemRegistry.READING_GLASSES.get(), ReadingGlassesCurioRenderer::new);
    }
}

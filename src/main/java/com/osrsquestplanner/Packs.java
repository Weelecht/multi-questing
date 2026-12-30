package com.osrsquestplanner;

import java.util.Collections;
import java.util.HashMap;
import java.util.Map;
import net.runelite.api.gameval.ItemID;

/**
 * Packs that shops sell in place of loose items, and what shops take in payment besides coins. The wiki's page of each pack says that it
 * holds 100 (read in December 2026). Only numbers of items: nothing here acts on the game.
 */
final class Packs
{
	private static final int HOLDS = 100;

	/** By the pack's number: what is in it. */
	static final Map<Integer, ShopList.Pack> ALL;
	/** By the name that the route uses for what a shop takes: the numbers of that item. */
	static final Map<String, int[]> COINS;

	private Packs()
	{
	}

	static
	{
		Map<Integer, ShopList.Pack> p = new HashMap<>();
		pack(p, ItemID.VIAL_EMPTY, ItemID.PACK_VIAL_EMPTY);
		pack(p, ItemID.VIAL_WATER, ItemID.PACK_VIAL_WATER);
		pack(p, ItemID.FEATHER, ItemID.PACK_FEATHER);
		pack(p, ItemID.FISHING_BAIT, ItemID.PACK_FISHING_BAIT);
		pack(p, ItemID.SLAYER_BROAD_ARROWHEAD, ItemID.PACK_SLAYER_BROAD_ARROWHEAD);
		pack(p, ItemID.SLAYER_BROAD_BOLT_UNFINISHED, ItemID.PACK_SLAYER_BROAD_BOLT_UNFINISHED);
		pack(p, ItemID.SOFTCLAY, ItemID.PACK_SOFTCLAY, ItemID.PACK_SOFTCLAY_GUILD, ItemID.STAR_PACK_SOFTCLAY);
		pack(p, ItemID.AMYLASE, ItemID.PACK_AMYLASE);
		pack(p, ItemID.AIRRUNE, ItemID.PACK_AIRRUNE, ItemID.PACK_AIRRUNE_TZHAAR);
		pack(p, ItemID.WATERRUNE, ItemID.PACK_WATERRUNE, ItemID.PACK_WATERRUNE_TZHAAR);
		pack(p, ItemID.EARTHRUNE, ItemID.PACK_EARTHRUNE, ItemID.PACK_EARTHRUNE_TZHAAR);
		pack(p, ItemID.FIRERUNE, ItemID.PACK_FIRERUNE, ItemID.PACK_FIRERUNE_TZHAAR);
		pack(p, ItemID.MINDRUNE, ItemID.PACK_MINDRUNE);
		pack(p, ItemID.CHAOSRUNE, ItemID.PACK_CHAOSRUNE);
		pack(p, ItemID.HUNTING_OJIBWAY_BIRD_SNARE, ItemID.PACK_OJIBWAY_BIRD_SNARE);
		pack(p, ItemID.HUNTING_BOX_TRAP, ItemID.PACK_BOX_TRAP);
		pack(p, ItemID.MAGIC_IMP_BOX, ItemID.PACK_MAGIC_IMP_BOX);
		pack(p, ItemID.OLIVEOIL4, ItemID.PACK_OLIVE_OIL);
		pack(p, ItemID.EYE_OF_NEWT, ItemID.PACK_EYE_NEWT);
		pack(p, ItemID.DTTD_BONE_CROSSBOW_BOLT, ItemID.PACK_BONE_BOLT);
		pack(p, ItemID.PLANTPOT_COMPOST, ItemID.PACK_PLANT_POT_COMPOST);
		pack(p, ItemID.SACK_EMPTY, ItemID.PACK_SACK);
		pack(p, ItemID.BASKET_EMPTY, ItemID.PACK_BASKET);
		pack(p, ItemID.PISCARILIUS_SANDWORMS, ItemID.PISCARILIUS_PACK_SANDWORMS);
		pack(p, ItemID.BUCKET_COMPOST, ItemID.PACK_COMPOST);
		pack(p, ItemID.JUG_EMPTY, ItemID.PACK_JUG_EMPTY);
		pack(p, ItemID.BUCKET_EMPTY, ItemID.PACK_BUCKET);
		pack(p, ItemID.SHARK_LURE, ItemID.SHARK_LURE_PACK);
		ALL = Collections.unmodifiableMap(p);

		Map<String, int[]> c = new HashMap<>();
		c.put("Coins", new int[]{ItemID.COINS});
		c.put("Tokkul", new int[]{ItemID.TZHAAR_TOKEN});
		c.put("Trading sticks", new int[]{ItemID.VILLAGE_TRADE_STICKS});
		c.put("Ecto-token", new int[]{ItemID.ECTOTOKEN});
		c.put("Archery ticket", new int[]{ItemID.ARCHERY_TICKET});
		c.put("Castle wars ticket", new int[]{ItemID.CASTLEWARS_TICKET});
		c.put("Golden nugget", new int[]{ItemID.MOTHERLODE_NUGGET});
		c.put("Mark of Grace", new int[]{ItemID.GRACE});
		c.put("Molch pearl", new int[]{ItemID.AERIAL_FISHING_PEARL});
		c.put("Stardust", new int[]{ItemID.STAR_DUST});
		c.put("Unidentified minerals", new int[]{ItemID.MGUILD_MINERALS});
		c.put("Numulite", new int[]{ItemID.FOSSIL_NUMULITE});
		c.put("Minnow", new int[]{ItemID.MINNOW});
		c.put("Death rune", new int[]{ItemID.DEATHRUNE});
		c.put("Blood rune", new int[]{ItemID.BLOODRUNE});
		COINS = Collections.unmodifiableMap(c);
	}

	private static void pack(Map<Integer, ShopList.Pack> all, int loose, int... packs)
	{
		for (int pack : packs)
		{
			all.put(pack, new ShopList.Pack(loose, HOLDS));
		}
	}
}

plugins { id("com.android.asset-pack") }

assetPack {
    packName.set("bergamot_tl")
    dynamicDelivery { deliveryType.set("on-demand") }
}

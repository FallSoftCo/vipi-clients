plugins { id("com.android.asset-pack") }

assetPack {
    packName.set("bergamot_pl")
    dynamicDelivery { deliveryType.set("on-demand") }
}

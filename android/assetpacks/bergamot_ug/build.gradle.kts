plugins { id("com.android.asset-pack") }

assetPack {
    packName.set("bergamot_ug")
    dynamicDelivery { deliveryType.set("on-demand") }
}

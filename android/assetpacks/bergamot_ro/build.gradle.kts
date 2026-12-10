plugins { id("com.android.asset-pack") }

assetPack {
    packName.set("bergamot_ro")
    dynamicDelivery { deliveryType.set("on-demand") }
}

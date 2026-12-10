plugins { id("com.android.asset-pack") }

assetPack {
    packName.set("bergamot_vi")
    dynamicDelivery { deliveryType.set("on-demand") }
}

plugins { id("com.android.asset-pack") }

assetPack {
    packName.set("bergamot_gu")
    dynamicDelivery { deliveryType.set("on-demand") }
}

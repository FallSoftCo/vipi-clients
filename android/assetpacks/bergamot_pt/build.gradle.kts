plugins { id("com.android.asset-pack") }

assetPack {
    packName.set("bergamot_pt")
    dynamicDelivery { deliveryType.set("on-demand") }
}

#!/usr/bin/env python

""" Python implementation of the B-COSFIRE algorithm.

B-COSFIRE aims to detect elongated patterns in images such as blood vessels in retinal images. 
It uses the existing COSFIRE (Combination Of Shifted Filter Responses) algorithm to get orientation selectivity. 
More specifically, the algorithm computes the weighted geometric mean of the output of a pool of Difference-of-Gaussians filters to detect vessel-like patterns in images.

This program is free software: you can redistribute it and/or modify it under
the terms of the BSD General Public License as published by The COSFIRE Consolidation Project, version 0.0.1.

This program is distributed in the hope that it will be useful, but WITHOUT
ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS
FOR A PARTICULAR PURPOSE. See the BSD General Public License for more details.
You should have received a copy of the BSD General Public License along with
this program. If not, see https://github.com/Brains-for-hire/bcosfire_python/blob/main/LICENSE.
"""


import numpy as np
import cosfire as c
import cv2
import math
import Tools.preprocess_bc as pp
import Tools.filters as filters
#import matplotlib.pyplot as plt
import parameter_estimation.parameter_est_AA as pa
from skimage.filters import frangi
#from PIL import Image

def BCOSFIRE(img_processed, mask, symmfilter = None, asymmfilter = None):
	## Model configuration
	proto_symm = np.zeros(shape=(201,201)).astype(np.uint8)
	proto_symm[:,100] = 255

	img_processed = 1 - img_processed

	cx, cy = (101,101)

	# Symmetrical filter
	cosfire_symm = c.COSFIRE(
		c.CircleStrategy(c.DoGFilter, (symmfilter['sigma'], 1), prototype=proto_symm, center=(cx,cy), rhoList=symmfilter['len'], sigma0=symmfilter['sigma0'],  alpha=symmfilter['alpha'],
		rotationInvariance = symmfilter['rotationInvariance'])
	   ).fit()
	resp_symm = cosfire_symm.transform(img_processed)

	# Asymmetrical filter
	cosfire_asymm = c.COSFIRE(
			c.CircleStrategy(c.DoGFilter, (asymmfilter['sigma'], 1), prototype=proto_symm, center=(cx,cy), rhoList=asymmfilter['len'], sigma0=asymmfilter['sigma0'],  alpha=asymmfilter['alpha'],
		rotationInvariance = asymmfilter['rotationInvariance'])
		   ).fit()

	asymmTuples = []
	for tupl in cosfire_asymm.strategy.tuples:
		if tupl[1] <= np.pi:
			asymmTuples.append(tupl)
	cosfire_asymm.strategy.tuples = asymmTuples
	resp_asymm = cosfire_asymm.transform(img_processed)

	resp		= resp_symm + resp_asymm
	resp_symm   = c.rescaleImage(resp_symm, 0, 255)
	resp_asymm  = c.rescaleImage(resp_asymm, 0, 255)

	resp		= np.multiply(resp, mask)
	resp		= c.rescaleImage(resp, 0, 255)

	resp = resp[50:-50, 50:-50]

	return resp

#filter_to_use = {"AUTO", "DRIVE", "STARE", "HRF"}
#threshold_method = {"AUTO", "ISODATA", "OTSU", "ADAPTIVE"}

def runProcess(img_rgb, fov = 45, filter_to_use = "AUTO", threshold_method = "ISODATA"): 

	img_rgb, preprcessedImage, bigmask, fovWidth = pp.preprocess2(img_rgb, threshold_offset = 0.5)

	if filter_to_use == "DRIVE":
		symmfilter, asymmfilter, sigma = configDRIVEFilter()

	elif filter_to_use == "STARE":
		symmfilter, asymmfilter, sigma = configSTAREFilter()

	elif filter_to_use == "HRF":
		symmfilter, asymmfilter, sigma = configFilter(fovWidth, fov)

	elif filter_to_use == "AUTO":
		symmfilter, asymmfilter, sigma = configFilter(fovWidth, fov)

	else:
		raise ValueError(f"Invalid 'filter_to_use' value : {filter_to_use}")
	#symmfilter, asymmfilter, sigma = configDRIVEFilter()
	#symmfilter, asymmfilter, sigma = configSTAREFilter()
	
	resp = BCOSFIRE(preprcessedImage, bigmask, symmfilter, asymmfilter)
	resp = resp*bigmask[50:-50, 50:-50]

	resp = frangi(255-resp,
				   sigmas = range (sigma, sigma+1, 1),
				   scale_step = sigma/2,
				   alpha = 1,
				   beta = 1,
				   gamma = 8
				   )
	segresp = post_processing(resp, min_size = 15)

	return segresp


def post_processing(resp, min_size = 0):

	resp  = cv2.normalize(src=resp,	 dst=None, alpha=0, beta=255, norm_type=cv2.NORM_MINMAX, dtype=cv2.CV_8U)
	thso  = filters.isodata(resp)
	segresp = (np.where(resp > thso, 255, 0)).astype(np.uint8)


	if min_size != 0:

		seg_cleaned   = filters.bwareaopen(segresp.astype(bool), minSize = min_size)
		seg_cleaned   = 1 - seg_cleaned

		seg_i_cleaned = filters.bwareaopen(seg_cleaned.astype(bool), minSize = min_size)

		kernel = np.ones((3,3),np.uint8)

		segresp = cv2.morphologyEx(((1 - seg_i_cleaned)*255).astype(np.uint8), cv2.MORPH_CLOSE, kernel)
		
	return segresp


def configFilter(fovWidth, fov, sigscale = 0.85):

	curPxr = fovWidth / fov #Default fov 45

	rmodel, rpred = pa.parameter_est()

	rmodel['s1'] = rmodel['s1'] * sigscale
	rmodel['r1'] = rmodel['r1'] * sigscale
	rmodel['s01'] = rmodel['s01'] * sigscale
	rmodel['a1'] = rmodel['a1'] * sigscale

	rmodel['s2'] = rmodel['s2'] * sigscale
	rmodel['r2'] = rmodel['r2'] * sigscale
	rmodel['s02'] = rmodel['s02'] * sigscale
	rmodel['a2'] = rmodel['a2'] * sigscale


	# Symmetric filter params

	symmfilter = dict() 

	symmfilter['sigma']				 =  rmodel['s1'][1] * curPxr + rmodel['s1'][0]
	symmfilter['len']				 =  range(0,int(rmodel['r1'][1] * curPxr + rmodel['r1'][0]),2)
	#print (symmfilter['len'])
	symmfilter['sigma0']			 =  (rmodel['s01'][1] * curPxr + rmodel['s01'][0])
	symmfilter['alpha']				 =  (rmodel['a1'][1] * curPxr + rmodel['a1'][0])
	symmfilter['rotationInvariance'] =  np.arange(12)/12*np.pi

	# Asymmfilter filter params

	asymmfilter = dict() 

	asymmfilter['sigma']			 = rmodel['s2'][1] * curPxr + rmodel['s2'][0]
	asymmfilter['len']				 = range(0, int(rmodel['r2'][1] * curPxr + rmodel['r2'][0]), 2)
	asymmfilter['sigma0']			 = (rmodel['s02'][1] * curPxr + rmodel['s02'][0])
	asymmfilter['alpha']			 = (rmodel['a2'][1] * curPxr + rmodel['a2'][0])
	asymmfilter['rotationInvariance']= np.arange(24)/12*np.pi

	sigma = math.floor (symmfilter['sigma'])

	if sigma <=0 :
		sigma = 1

	
	return symmfilter, asymmfilter, sigma

def configDRIVEFilter():

	# Symmetric filter params

	symmfilter = dict() 

	symmfilter['sigma']						= 2.4
	symmfilter['len']						= range(0,9,2)
	symmfilter['sigma0']					= 3
	symmfilter['alpha']						= 0.7
	symmfilter['rotationInvariance']		= np.arange(12)/12*np.pi

	# Asymmfilter filter params

	asymmfilter = dict() 

	asymmfilter['sigma']					= 1.8
	asymmfilter['len']						= range(0,23,2)
	asymmfilter['sigma0']					= 2
	asymmfilter['alpha']					= 0.1
	asymmfilter['rotationInvariance']		= np.arange(24)/12*np.pi

	sigma = math.floor (symmfilter['sigma'])

	if sigma <1 :
		sigma = 1

	return symmfilter, asymmfilter, sigma

def configSTAREFilter():

	# Symmetric filter params

	symmfilter = dict() 

	symmfilter['sigma']						= 2.7
	symmfilter['len']						= range(0,13,2)
	symmfilter['sigma0']					= 1
	symmfilter['alpha']						= 0.6
	symmfilter['rotationInvariance']		= np.arange(12)/12*np.pi

	# Asymmfilter filter params

	asymmfilter = dict() 

	asymmfilter['sigma']					= 2.1
	asymmfilter['len']						= range(0,25,2)
	asymmfilter['sigma0']					= 1
	asymmfilter['alpha']					= 0.1
	asymmfilter['rotationInvariance']		= np.arange(24)/12*np.pi

	sigma = math.floor (symmfilter['sigma'])

	if sigma <=0 :
		sigma = 1
	
	return symmfilter, asymmfilter, sigma
"""
def main():

	img_rgb = cv2.cvtColor(cv2.imread(sys.argv[1],1), cv2.COLOR_BGR2RGB)
	segresp = runProcess(img_rgb)

	_, ax = plt.subplots(2, sharey=True, sharex=True, figsize=(20, 20))

	ax[0].axis('off')
	ax[0].imshow(img_rgb, cmap="gray")

	ax[1].axis('off')
	ax[1].imshow(segresp, cmap="gray")

	plt.show()


if __name__ == '__main__':
    main()
"""

import numpy as np
from parameter_estimation.precision import Precision

def azzopardi_regularize_prediction (prediction = None):

	p = Precision()

	regularize_prediction = dict()

	for key in prediction:

		pr_ = np.array(prediction[key])
		pr_[pr_ < 0] = 0
		regularize_prediction[key] = p.num2cell(pr_)

	#print (prediction)

	return regularize_prediction